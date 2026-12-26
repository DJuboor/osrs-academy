import content.skill.farming.CropGrowth
import core.ServerConstants
import core.api.log
import core.cache.Cache
import core.cache.crypto.ISAACCipher
import core.cache.crypto.ISAACPair
import core.game.interaction.ScriptProcessor
import core.game.node.Node
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.VarpManager
import core.game.node.entity.player.info.PlayerDetails
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.info.login.PlayerSaveParser
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.entity.player.link.IronmanMode
import core.game.node.entity.player.link.SavedData
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.shops.Shop
import core.game.shops.ShopItem
import core.game.system.config.ConfigParser
import core.game.system.config.ServerConfigParser
import core.game.system.timer.TimerRegistry
import core.game.system.timer.impl.AntiMacro
import core.game.system.timer.impl.Disease
import core.game.system.timer.impl.Poison
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionChunk
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.game.world.update.ChunkUpdateTracker
import core.game.world.update.UpdateSequence
import core.net.IoSession
import core.net.packet.IoBuffer
import core.net.packet.PacketProcessor
import core.tools.Log
import org.rs09.consts.Items
import java.net.URI
import java.nio.ByteBuffer

object TestUtils {
    var uidCounter = 0
    const val PLAYER_DEATH_TICKS = 14

    fun getMockPlayer(name: String, ironman: IronmanMode = IronmanMode.NONE, rights: Rights = Rights.ADMINISTRATOR, isBot: Boolean = false): MockPlayer {
        val p = MockPlayer(name, isBot)
        p.ironmanManager.mode = ironman
        p.details.accountInfo.uid = uidCounter++
        p.setPlaying(true)
        p.playerFlags.lastSceneGraph = p.location ?: ServerConstants.HOME_LOCATION
        Repository.addPlayer(p)
        p.details.rights = rights
        if (ClientView.sweeping && !isBot) ClientView.watch(p)
        return p
    }

    fun getMockShop(name: String, general: Boolean, highAlch: Boolean, vararg stock: Item) : Shop {
        return Shop(
            name,
            stock.map { ShopItem(it.id, it.amount, 100) }.toTypedArray(),
            general,
            highAlch = highAlch
        )
    }

    fun getMockTokkulShop(name: String, vararg stock: Item) : Shop {
        return Shop(
            name,
            stock.map { ShopItem(it.id, it.amount, 100) }.toTypedArray(),
            currency = Items.TOKKUL_6529
        )
    }

    fun preTestSetup() {
        if(ServerConstants.DATA_PATH == null) {
            ServerConfigParser.parse(this::class.java.getResource("test.conf"))
            System.getProperty("test.saves")?.let { ServerConstants.PLAYER_SAVE_PATH = it } // each fork its own saves (pom.xml's surefire)
            System.getProperty("test.logs")?.let { dir -> ServerConstants.LOGS_PATH = dir // and its own player log database
                platform.agent.Restart.file = { java.io.File(dir, "ai-restart.json") } } // and what its AIs keep over a restart
            Cache.init(ServerConstants.CACHE_PATH) // data/cache, built by tools/cache/build.sh
            RegionChunk.dirtyListener = ChunkUpdateTracker // as GameWorld.prompt: a tick's end clears the chunks it flagged, else each change is sent again every tick
            ConfigParser().prePlugin()
            ConfigParser().postPlugin()
            registerTimers()
            registerQuests()
        }
    }

    /**
     * Every quest is registered, as on the server (ClassScanner), from the package they all live in: a test that marks a
     * prerequisite quest complete finds it whether or not that quest's own test class has loaded. A test's own register
     * call replaces the entry.
     */
    fun registerQuests() {
        io.github.classgraph.ClassGraph().enableClassInfo().acceptPackages("content.quest").scan().use { scan ->
            for (info in scan.getSubclasses(core.game.node.entity.player.link.quest.Quest::class.java.name)) {
                if (info.isAbstract) continue
                try {
                    val quest = info.loadClass().getDeclaredConstructor().newInstance() as core.game.node.entity.player.link.quest.Quest
                    if (core.game.node.entity.player.link.quest.QuestRepository.getQuests()[quest.quest] == null)
                        core.game.node.entity.player.link.quest.QuestRepository.register(quest)
                } catch (e: Throwable) { /* a quest with no plain constructor registers in its own test */ }
            }
        }
    }

    fun registerTimers() { //allow timers to be registered for use by tests
        TimerRegistry.registerTimer(Poison())
        TimerRegistry.registerTimer(Disease())
        TimerRegistry.registerTimer(CropGrowth())
        TimerRegistry.registerTimer(AntiMacro())
    }

    fun loadFile(path: String) : URI? {
        return this::class.java.getResource(path)?.toURI()
    }

    fun advanceTicks(amount: Int, skipPulseUpdates: Boolean = true) {
        log(this::class.java, Log.FINE,  "Advancing ticks by $amount.")
        for(i in 0 until amount) {
            GameWorld.majorUpdateWorker.handleTickActions(skipPulseUpdates)
            ClientView.checkAll()
        }
    }

    fun simulateInteraction (player: Player, target: Node, optionIndex: Int, iface: Int = -1, child: Int = -1) {
        when (target) {
            is GroundItem -> PacketProcessor.enqueue(core.net.packet.`in`.Packet.GroundItemAction(player, optionIndex, target.id, target.location.x, target.location.y))
            is Item -> PacketProcessor.enqueue(core.net.packet.`in`.Packet.ItemAction(player, optionIndex, target.id, target.slot, iface, child))
            is NPC -> PacketProcessor.enqueue(core.net.packet.`in`.Packet.NpcAction(player, optionIndex, target.clientIndex))
            is core.game.node.scenery.Scenery -> PacketProcessor.enqueue(core.net.packet.`in`.Packet.SceneryAction(player, optionIndex, target.id, target.location.x, target.location.y))
        }
        advanceTicks(1, true)
    }
}

class MockPlayer(name: String, val isBot: Boolean) : Player(PlayerDetails(name)), AutoCloseable {
    var hasInit = false
    init { configureBasicProperties(); flagTutComplete(false); init(); flagTutComplete(true) }

    fun configureBasicProperties() {
        this.details.session = MockSession()
        this.location = ServerConstants.HOME_LOCATION
        this.properties.attackStyle = WeaponInterface.AttackStyle(0, WeaponInterface.BONUS_CRUSH)
        this.artificial = isBot
    }

    fun flagTutComplete(complete: Boolean) {
        this.setAttribute("/save:tutorial:complete", complete)
        this.setAttribute("/save:rules:confirmed", complete)
    }

    /** Whether it is drawn and moved as a person is (WorldScaleBenchTest): its updates built and written to its session,
     *  its chunk and its scene's anchor kept by the walking queue and teleports alone. Set once it stands where it starts. */
    var renders = false

    override fun update() {
        //do nothing. This is for rendering stuff. We don't render a mock player. Not until the spaghetti is less spaghetti.
        if (renders) super.update()
    }

    override fun init() {
        if (hasInit) return
        hasInit = true
        super.init()
    }

    override fun close() {
        ClientView.unwatch(this)
        Repository.removePlayer(this)
        UpdateSequence.renderablePlayers.remove(this)
        finishClear()
    }

    override fun setLocation(location: Location) {
        if (renders && !(ClientView.sweeping && ClientView.setByTest())) { super.setLocation(location); return }
        // as RegionManager.move does for a real player: out of the chunk it leaves (else a copy it left never sleeps)
        this.location?.let { old -> if (old.chunk !== location.chunk) { old.chunk.players.removeIf { it === this }; RegionManager.playersChanged(old) } }
        super.setLocation(location)
        if (location.chunk.players.none { it === this }) location.chunk.addPlayer(this)
        RegionManager.playersChanged(location)
        location.region.flagActive()
        if (renders) { // a sweep's: the client is told as a teleport tells it
            properties.isTeleporting = true
            val scene = playerFlags.lastSceneGraph
            if (scene == null || kotlin.math.abs(scene.regionX - location.regionX) >= 4 || kotlin.math.abs(scene.regionY - location.regionY) >= 4) playerFlags.isUpdateSceneGraph = true
        } else this.playerFlags.lastSceneGraph = location
        zoneMonitor.updateLocation(walkingQueue.footPrint)
    }

    fun relog(ticksToWait: Int = -1) {
        val json = PlayerSaver(this).populate()
        val parse = PlayerSaveParser(this)
        parse.saveFile = json

        close()
        timers.clearTimers()
        inventory.clear()
        bank.clear()
        equipment.clear()
        skills = Skills(this)
        savedData = SavedData(this)
        questRepository = QuestRepository(this)
        varpManager = VarpManager(this)
        varpMap.clear()
        saveVarp.clear()
        scripts = ScriptProcessor(this)
        clearAttributes()
        hasInit = false

        if (ticksToWait > 0) TestUtils.advanceTicks(ticksToWait, false)

        UpdateSequence.renderablePlayers.sync() // off the render list first: a login is a new player, this the same one
        configureBasicProperties()
        parse.parseData()
        init()
        if (ClientView.sweeping && !isBot) ClientView.watch(this)
    }

    override fun debug(string: String?) {
        log (this::class.java, Log.DEBUG, "[$name] -> Received Debug: $string")
    }
}

open class MockSession(address: String? = null) : IoSession(null, null, address) {
    val receivedPackets = ArrayList<Packet>()
    var disconnected = false

    @Suppress("ArrayInDataClass")
    data class Packet(val opcode: Int, val payload: ByteArray, val header: core.net.packet.PacketHeader = core.net.packet.PacketHeader.NORMAL)

    override fun getRemoteAddress(): String? {
        return "127.0.0.1"
    }

    override fun write(context: Any, instant: Boolean) {
        if (platform.relay.Passage.mutes(this)) return // as IoSession.write
        if(context is IoBuffer) {
            // academy: keep only the recent packets; a player that lives through thousands of ticks of area updates
            // otherwise holds the whole history and the suite's forked JVM runs out of heap
            if (receivedPackets.size >= 8192) receivedPackets.subList(0, 4096).clear()
            // only the bytes written: array() is the whole backing buffer (2 KB, or 64 KB for var-short packets), and
            // kept whole the mock players' packets filled most of the 4g heap
            receivedPackets.add(Packet(context.opcode(), context.array().copyOf(context.readableBytes()), context.header))
        }
    }

    fun hasPacketReady(opcode: Int) : Boolean {
        for(pkt in receivedPackets) if(pkt.opcode == opcode) return true
        return false
    }

    fun getPacketsWithOpcode(opcode: Int) : ArrayList<ByteArray> {
        val list = ArrayList<ByteArray>()
        for(pkt in receivedPackets) if(pkt.opcode == opcode) list.add(pkt.payload)
        return list
    }

    // one pair, as a real session keeps: a new cipher a packet (its seeding runs the generator three times) was a fifth
    // of a crowd's tick in TickBenchTest
    private val isaac = ISAACPair(ISAACCipher(intArrayOf(0)), ISAACCipher(intArrayOf(0)))
    override fun getIsaacPair(): ISAACPair = isaac

    override fun queue(buffer: ByteBuffer?) {}

    override fun leave() { setObject(null) }

    override fun write() {}

    override fun disconnect() {disconnected = true}

    fun clear() {
        receivedPackets.clear()
    }

}

package core.game.world

import core.api.*
import core.cache.Cache
import core.cache.def.impl.SceneryDefinition
import core.game.node.entity.player.Player
import core.game.system.SystemManager
import core.game.system.SystemState
import core.game.system.task.Pulse
import core.game.system.task.TaskExecutor
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.plugin.CorePluginTypes.StartupPlugin
import core.tools.RandomFunction
import core.ServerConstants
import core.ServerStore
import core.auth.AuthProvider
import core.auth.Auth
import core.game.system.config.ConfigParser
import core.game.world.map.RegionChunk
import core.game.world.repository.Repository
import core.game.world.update.ChunkUpdateTracker
import core.plugin.ClassScanner
import core.storage.AccountStorageProvider
import core.tools.Log
import core.worker.MajorUpdateWorker
import java.text.SimpleDateFormat
import java.util.*
import java.util.function.Consumer
import kotlin.collections.ArrayList

/**
 * Represents the game world.
 * @author Ceikry
 */
object GameWorld {
    @JvmStatic
    val worldPersists = ArrayList<PersistWorld>()

    /**
     * The major update worker.
     */
    @JvmStatic
    val majorUpdateWorker = MajorUpdateWorker()

    /**
     * Login listeners
     */
    @JvmStatic
    val loginListeners = ArrayList<LoginListener>()

    /**
     * Logout listeners
     */
    @JvmStatic
    val logoutListeners = ArrayList<LogoutListener>()

    /**
     * Tick listeners
     */
    @JvmStatic
    val tickListeners = ArrayList<TickListener>()

    /**
     * Startup Listeners
     */
    @JvmStatic
    val startupListeners = ArrayList<StartupListener>()

    /**
     * Shutdown Listeners
     */
    @JvmStatic
    val shutdownListeners = ArrayList<ShutdownListener>()

    @JvmStatic
    val STARTUP_PLUGINS: List<StartupPlugin> = ArrayList()
    private val configParser = ConfigParser()
    /**
     * The game settings to use.
     */
    @JvmStatic
    var settings: GameSettings? = null
    @JvmStatic
    val authenticator: AuthProvider<*>
        get() = Auth.authenticator
    @JvmStatic
    val accountStorage: AccountStorageProvider
        get() = Auth.storageProvider
    /**
     * The current amount of (600ms) cycles elapsed.
     */
    @JvmStatic
    var ticks = 0

    @JvmStatic
    var Pulser = PulseRunner()

    /**
     * Submits a pulse.
     *
     * @param pulse the pulse.
     */
    @Deprecated("", ReplaceWith("Pulser.submit(pulse!!)", "core.game.world.GameWorld.Pulser"))
    fun submit(pulse: Pulse?) {
        Pulser.submit(pulse!!)
    }

    fun pulse() {
        ticks++
        platform.clock.GameClock.tick() // academy: the game clock moves on 600 ms a tick
        platform.live.Health.ticked() // academy: when the last tick completed, for /api/world and the watchdog
        if (!platform.rl.Lockstep.on) { // academy: no autosave in lockstep: at thousands of ticks a second it would save hundreds of times a second; logout still saves
            // academy: each save's text is built here, in the tick, and only written elsewhere (PlayerSaver.write), never
            // read from live containers while the tick changes them. Each player is saved every
            // AUTOSAVE_TICKS, a fiftieth of them a tick ([autosaveDue]): all at once made every fiftieth tick a second
            // long at 1,000 people. The tick's texts are built on the render's threads while
            // the tick thread waits, each from its own player's state with nothing changing under it, and handed to the
            // save thread in the players' order: one after another they were 0.6 ms a player, 120 ms a tick at 10,000 people
            val due = ArrayList<Player>()
            for (p in Repository.players) if (p != null && !p.isArtificial && p.isPlaying && autosaveDue(p.index, ticks)) due += p
            val texts = arrayOfNulls<String>(due.size)
            core.game.world.update.RenderPass.forEach(due.size, 1) { i ->
                try { texts[i] = core.game.node.entity.player.info.login.PlayerSaver(due[i]).render() } catch (t: Throwable) { t.printStackTrace() }
            }
            for (i in due.indices) texts[i]?.let { core.game.node.entity.player.info.login.PlayerSaver.write(due[i].name, it) }
        }
    }

    /** academy: every player's autosave comes round once in this many ticks. */
    const val AUTOSAVE_TICKS = 50

    /** academy: whether the player in slot [index] is autosaved on [tick]: each slot once in [AUTOSAVE_TICKS], the slots spread over them. */
    @JvmStatic
    fun autosaveDue(index: Int, tick: Int): Boolean = Math.floorMod(index - tick, AUTOSAVE_TICKS) == 0

    fun checkDay(): Int {
        val weeklySdf = SimpleDateFormat("u")
        return weeklySdf.format(platform.clock.GameClock.date()).toInt() // academy: game clock
    }

    /**
     * Prompts the [GameWorld] to begin it's initialization.
     *
     * @param directory the directory to the properties.
     * @throws Throwable when the exception occurs.
     */
    @Throws(Throwable::class)
    fun prompt(directory: String?) {
        prompt(true, directory)
    }

    /**
     * Prompts the game world.
     *
     * @param running if running.
     * @throws Throwable the throwable.
     */
    @Throws(Throwable::class)
    @JvmStatic
    fun prompt(running: Boolean) {
        prompt(running, "server.properties")
    }

    /**
     * Prompts the [GameWorld] to begin its initialization.
     *
     * @param run       If the server should be running.
     * @param directory the path to the dir.
     * @throws Throwable When an exception occurs.
     */
    @Throws(Throwable::class)
    fun prompt(run: Boolean, directory: String?){
        log(GameWorld::class.java, Log.FINE, "Prompting ${settings?.name} Game World...")
        // academy: the boot's steps and their milliseconds, logged in one line once it is done (what a restart waits for)
        val began = System.nanoTime() / 1_000_000
        var mark = began
        val took = LinkedHashMap<String, Long>()
        fun step(name: String, over: Long = 0, rest: String = name) { val now = System.nanoTime() / 1_000_000; took.merge(if (now - mark >= over) name else rest, now - mark, Long::plus); mark = now }
        // academy: the classpath scan reads only the jar: it runs beside the cache's and configs' load (its step below is the wait for what is left of it)
        val scanned = ClassScanner.scanAhead()
        Cache.init(ServerConstants.CACHE_PATH)
        core.cache.OlderCaches.open()
        RegionChunk.dirtyListener = ChunkUpdateTracker
        //go overboard with checks to make sure dev mode authenticator never triggers on live
        Auth.configure()
        ConfigParser().prePlugin()
        step("configs")
        scanned.join()
        step("class scan")
        ClassScanner.loadPureInterfaces()
        step("content")
        ClassScanner.loadTimers()
        step("timers")
        ClassScanner.loadSideEffectfulPlugins()
        ClassScanner.scanResults.close() // academy: the classpath scan is read by the four loads above and by nothing after
        step("plugins")
        configParser.postPlugin()
        step("post-plugin configs")
        // academy: the static startups (spawns, scenery, zones, the planner) before the live ones and the live state, so a
        // ship's standby (platform.live.Standby) does them during the update's countdown and holds before the rest
        startupListeners.filter { !it.javaClass.isAnnotationPresent(LiveStartup::class.java) }.forEach { it.startup(); step(it.javaClass.simpleName, 250, "other startups") }
        if (!platform.rl.Lean.on) // academy: a lean world reads an examine when it is asked for
        SceneryDefinition.getDefinitions().values.forEach(Consumer { obj: SceneryDefinition -> obj.examine })
        step("examines")
        if (platform.live.Standby.on) { System.gc(); step("gc"); platform.live.Standby.hold(); step("standby") }
        // academy: the live state from here: the server store and the other persisted world state, the live startups
        // (the database's login lock, the exchange, the agent layer), the players' log database and the bots
        val s = worldPersists.filterIsInstance<ServerStore>().first()
        if (!platform.relay.Crossing.coming) { // else they come from the server before this one
            s.parse()
            worldPersists.filter { it !is ServerStore }.forEach { it.parse() }
        }
        step("stores")
        startupListeners.filter { it.javaClass.isAnnotationPresent(LiveStartup::class.java) }.forEach { it.startup(); step(it.javaClass.simpleName, 250, "other startups") }
        // academy: the players' log database opened here, not in the tick of its first row (170 ms of one)
        try { core.game.node.entity.player.info.PlayerMonitor.init() } catch (t: Throwable) { t.printStackTrace() }
        // academy: the bots' first tick (their classes, gear tables and home regions, 350 ms and more) is paid here, before
        // the world ticks, not in its first tick
        if (!platform.relay.Crossing.coming) platform.bots.minigames.MinigameBots.tick()
        step("bots")

        if (ServerConstants.PRELOAD_MAP) {
            //force early loading of all commonly accessed regions to improve performance at the cost of memory usage
            (7483..15420).forEach { id -> RegionManager.forId(id).also { Region.load(it) } }
        }

        // academy: a standby collected before it held; what the live part made is little
        if (!platform.live.Standby.on) { System.gc(); step("gc") }
        log(GameWorld::class.java, Log.INFO, "boot: ${System.nanoTime() / 1_000_000 - began} ms: " + took.entries.joinToString { "${it.key} ${it.value}" })
        // academy: the tick loop starts here, after the examine preload and the full collection above; it started before
        // them, so the collection's pause landed in the world's first ticks (worst tick 800-1,800 ms after a restart)
        if (run) {
            SystemManager.flag(if (settings?.isDevMode == true) SystemState.PRIVATE else SystemState.ACTIVE)
        }
    }

    /**
     * Called when the server shuts down.
     *
     * @throws Throwable When an exception occurs.
     */
    @Throws(Throwable::class)
    fun shutdown() {
        SystemManager.flag(SystemState.TERMINATED)
    }

    /**
     * Checks if its the economy world.
     *
     * @return `True` if so.
     */
    @JvmStatic
    val isEconomyWorld: Boolean
        get() = false

    private fun generateLocation(): Location {
        val random_location = Location(3075 + RandomFunction.random(-15, 15), 3954 + RandomFunction.random(-15, 15), 0)
        if (!RegionManager.isTeleportPermitted(random_location)) {
            return generateLocation()
        }
        return if (RegionManager.getObject(random_location) != null) {
            generateLocation()
        } else random_location
    }
}

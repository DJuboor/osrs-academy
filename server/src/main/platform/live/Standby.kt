package platform.live

import core.ServerConstants
import core.api.log
import core.tools.Log
import java.io.File
import java.lang.management.ManagementFactory
import java.util.concurrent.CountDownLatch
import javax.management.ObjectName

/**
 * A ship's warm standby (deploy/stack.sh standby, then go): the next build's server, started during the update's
 * countdown with STANDBY=1 beside the world it replaces, does every static part of its boot (the cache, the class scan,
 * configs, content, plugins, the startups that read nothing live: GameWorld.prompt) and then holds ([hold]) before
 * anything shared or live: the server store, the database's login lock, the Grand Exchange, bots, the agent layer, the
 * ports. Until then it writes nothing in the data folder (its GC log is in /tmp; the planner's snapshot waits, [awaitGo]).
 * Once the old world has saved and stopped, the ship makes [GO] in the container and the boot goes on from the hold.
 * Without STANDBY a boot passes the hold at once.
 */
object Standby {
    @JvmStatic val on = System.getenv("STANDBY") == "1"
    /** Made by this process at the hold: the ship sees the standby is ready. Both in the container's /tmp, outside the data folder. */
    const val HELD = "/tmp/academy.held"
    /** Made by the ship (docker exec) once the old world has stopped. */
    const val GO = "/tmp/academy.go"

    private val went = CountDownLatch(if (on) 1 else 0)
    /** When the go came (wall clock); 0 before it, and in a boot that stood by for nothing. */
    @Volatile @JvmStatic var wentAt = 0L; private set

    /** At the process's start: a mark left by this container's last run (a restart) is no hold of this one. */
    @JvmStatic fun starting() { if (on) File(HELD).delete() }

    /** Waits at the hold for [GO]; at once without STANDBY. */
    @JvmStatic fun hold() {
        if (!on) return
        platform.relay.Crossing.listen()
        File(HELD).createNewFile()
        log(Standby::class.java, Log.INFO, "standby: holding before the live state; waiting for $GO")
        while (!File(GO).exists() && !platform.relay.Crossing.coming) Thread.sleep(25)
        wentAt = System.currentTimeMillis()
        log(Standby::class.java, Log.INFO, "standby: go")
        gcLogHere()
        went.countDown()
    }

    /** Blocks until the boot has passed the hold: what writes the data folder waits here. */
    @JvmStatic fun awaitGo() = went.await()

    /** The GC log, in /tmp while standing by (world.yml's GC_LOG), moved to the data folder's logs as a plain boot has it. */
    private fun gcLogHere() {
        try {
            val dc = ObjectName("com.sun.management:type=DiagnosticCommand")
            val server = ManagementFactory.getPlatformMBeanServer()
            fun vmLog(vararg args: String) = server.invoke(dc, "vmLog", arrayOf<Any>(args), arrayOf(Array<String>::class.java.name))
            vmLog("disable")   // every output; the JVM's default (warnings to stdout) is put back with the GC file
            vmLog("output=stdout", "what=all=warning", "decorators=uptime,level,tags")
            vmLog("output=file=${File(ServerConstants.DATA_PATH ?: "data", "logs/gc.log").path}", "what=gc", "decorators=time,uptime", "output_options=filecount=4,filesize=10m")
        } catch (e: Exception) {
            log(Standby::class.java, Log.WARN, "standby: the GC log stays where it was: $e")
        }
    }
}

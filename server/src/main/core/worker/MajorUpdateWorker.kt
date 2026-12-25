package core.worker

import core.Server
import core.ServerConstants
import core.ServerStore
import core.api.log
import core.api.submitWorldPulse
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.game.world.update.UpdateSequence
import platform.integrations.grafana.Grafana
import core.net.IoSession
import core.net.packet.PacketProcessor
import core.net.packet.PacketWriteQueue
import core.plugin.CorePluginTypes.Managers
import core.tools.Log
import core.tools.NetworkReachability
import core.tools.colorize
import java.lang.Long.max
import java.text.SimpleDateFormat
import java.util.*
import kotlin.system.exitProcess

/**
 * Handles the running of pulses and writing of masks, etc
 * @author Ceikry
 */
class MajorUpdateWorker {
    var running: Boolean = false
    var started = false
    val sequence = UpdateSequence()
    val sdf = SimpleDateFormat("HHmmss")
    val worker = Thread {
        Thread.currentThread().name = "Major Update Worker"
        started = true
        if (!platform.rl.Lockstep.on) Thread.sleep(ServerConstants.TICK_MS) // academy: a lockstep world has no clock to wait on
        while (running) {
            if (platform.rl.Lockstep.on && !platform.rl.Lockstep.awaitTick()) continue // academy: lockstep: a tick runs only when a step asks for one
            val worked = tick()
            if (platform.rl.Lockstep.on) continue // academy: lockstep: the next tick follows at once, when one is asked for
            platform.relay.Crossing.rest(max(ServerConstants.TICK_MS - worked, 0)) // academy: a sleep, but that players come from the server before this one as they are sent
        }

        log(this::class.java, Log.FINE,  "Update worker stopped.")
    }

    /** academy: ends [session] once nothing has come from its client for [IoSession.QUIET_MS]. */
    internal fun endIfQuiet(session: core.net.IoSession, now: Long = System.currentTimeMillis()) {
        if (now - session.lastPing <= core.net.IoSession.QUIET_MS) return
        session.lastPing = Long.MAX_VALUE
        session.disconnect("the world closed it: nothing came from the client for ${core.net.IoSession.QUIET_MS / 1000} s")
    }

    /** academy: one tick, every part of it, as the loop above runs it; its working time in ms (the whole-tick bench runs it too). */
    fun tick(): Long {
        Grafana.startTick()
        val start = System.currentTimeMillis()
        val cpuStart = platform.live.TickTimes.threadCpuNs() // academy: the tick's own CPU, which a busy host doesn't inflate
        val startNs = System.nanoTime() // academy: the running totals (TickTimes.totals)
        val gcStart = platform.live.TickTimes.gcMs() // academy: the collections' pauses within the tick, as its part gc_pause
        platform.live.TickTimes.part("heartbeat") { Server.heartbeat() }

        if (Server.networkReachability == NetworkReachability.Reachable)
            handleTickActions()
        else
            tickOffline()

        platform.live.TickTimes.part("ping_checks") { for (player in Repository.players.filter { !it.isArtificial }) {
            endIfQuiet(player.session)
            if (!player.isActive && !Repository.disconnectionQueue.contains(player.name) && player.getAttribute("logged-in-fully", false)) {
                //if player has somehow been set as inactive without being queued for disconnection, do that now. This is a failsafe, and should not be relied on.
                //if you made a change, and now this is suddenly getting triggered a lot, your change is probably bad.
                player?.session?.disconnect()
                log(MajorUpdateWorker::class.java, Log.WARN, "Manually disconnecting ${player.name} because they were set as inactive without being disconnected. This is bad.")
            }
        } }

        platform.live.TickTimes.part("time_gates") { platform.scaling.TimeGates.tick() } // academy: daily and weekly resets on game time on a fast preset

        //Handle daily restart if enabled
        if (sdf.format(platform.clock.GameClock.date()).toInt() == 0) { // academy: game clock

            if (GameWorld.checkDay() == 1 && !platform.scaling.TimeGates.fast) {//monday // academy: the game-time resets replace these
                ServerStore.clearWeeklyEntries()
            }

            if (!platform.scaling.TimeGates.fast) ServerStore.clearDailyEntries() // academy
            if (ServerConstants.DAILY_RESTART) {
                for (player in Repository.players.filter { !it.isArtificial }) {
                    player.packetDispatch.sendSystemUpdate(500)
                }
                Repository.sendNews(colorize("%RSERVER GOING DOWN FOR DAILY RESTART IN 5 MINUTES!"))
                ServerConstants.DAILY_RESTART = false
                submitWorldPulse(object : Pulse(100) {
                    var counter = 0
                    override fun pulse(): Boolean {
                        counter++
                        for (player in Repository.players.filter { !it.isArtificial }) {
                            player.packetDispatch.sendSystemUpdate((5 - counter) * 100)
                        }
                        if (counter == 5) {
                            exitProcess(0)
                        }
                        Repository.sendNews(colorize("%RSERVER GOING DOWN FOR DAILY RESTART IN ${5 - counter} MINUTE${if (counter < 4) "S" else ""}!"))
                        return false
                    }
                })
            }
        }

        platform.live.TickTimes.addPart("gc_pause", (platform.live.TickTimes.gcMs() - gcStart) * 1_000_000)
        val end = System.currentTimeMillis()
        Grafana.totalTickTime = (end - start).toInt()
        platform.live.TickTimes.tickDone(System.nanoTime() - startNs)
        platform.live.TickTimes.recordCpu(platform.live.TickTimes.threadCpuNs() - cpuStart)
        platform.live.TickTimes.record(end - start, longArrayOf(Grafana.packetProcessTime.toLong(), Grafana.botPulseTime.toLong(), Grafana.otherPulseTime.toLong(),
            Grafana.npcTickTime.toLong(), Grafana.playerTickTime.toLong(), Grafana.playerRenderTime.toLong())) // academy: the last minute's tick times and their phases, for /api/world and /metrics
        Grafana.endTick()
        return end - start
    }

    fun tickOffline()
    {
        Repository.disconnectionQueue.update() //continue processing disconnection queue
        GameWorld.pulse() //continue incrementing the global tick count
    }

    fun handleTickActions(skipPulseUpdate: Boolean = false) {
        platform.relay.Crossing.began = System.currentTimeMillis() // academy: the server after this one keeps its time
        IoSession.holdTickWrites() // academy: the tick's game packets go out together at its end
        try {
            platform.live.TickTimes.part("crossing") { platform.relay.Crossing.tickStart() } // academy: players come from the server before this one
            platform.live.TickTimes.part("seats") {
                platform.agent.Agents.tickStart() // academy: a paced seat's late step (Env.paced), as the last tick's end left the world
                platform.rl.Seats.tickStart() // academy: a seated bot's act that missed the last tick's end, played as Env.paced's
            }
            var packetStart = System.currentTimeMillis()
            platform.live.TickTimes.part("packets") { PacketProcessor.processQueue() }
            Grafana.packetProcessTime = (System.currentTimeMillis() - packetStart).toInt()

            //disconnect all players waiting to be disconnected
            platform.live.TickTimes.part("disconnects") { Repository.disconnectionQueue.update() }

            if (!skipPulseUpdate) {
                platform.live.TickTimes.part("pulses") { GameWorld.Pulser.updateAll() }
            }
            GameWorld.tickListeners.forEach { l -> platform.live.TickTimes.part(l.javaClass.simpleName) { l.tick() } } // academy: each listener's share, on /metrics

            platform.live.TickTimes.part("sequence_start") { sequence.start() }
            platform.live.TickTimes.part("render") { sequence.run() }
            platform.live.TickTimes.part("sequence_end") { sequence.end() }

            //increment global ticks variable
            platform.live.TickTimes.part("world_pulse") { GameWorld.pulse() }
            //tick all manager plugins
            platform.live.TickTimes.part("managers") { Managers.tick() }
            platform.live.TickTimes.part("seats") { // academy: the tick's every part timed, so /metrics' parts account for its "other"
                platform.rl.People.tick() // academy: a person's side of a champion's duel, sampled where a lockstep step reads its observation
                platform.agent.Agents.tickEnd() // academy: a paced seat's step (Env.paced), where a lockstep step reads and clicks
                platform.rl.Seats.tickEnd() // academy: the minigame bots seated with the seat server, stepped as a paced seat is
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            try {
                platform.live.TickTimes.part("packet_flush") { PacketWriteQueue.flush() }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                platform.live.TickTimes.part("release_writes") { IoSession.releaseTickWrites() }
                platform.live.TickTimes.part("crossing") { platform.relay.Crossing.tickEnd() } // academy: and go to the one after it
            }
        }
    }

    fun start() {
        if (!started) {
            running = true
            worker.start()
        }
    }

    fun stop() {
        running = false
        worker.interrupt()
    }
}

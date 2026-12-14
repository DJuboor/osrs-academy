package core.game.world

import core.api.log
import core.game.system.task.Pulse
import core.game.bots.GeneralBotCreator
import core.tools.Log
import core.tools.SystemLogger
import java.util.concurrent.LinkedBlockingQueue
import platform.integrations.grafana.*
class PulseRunner {
    private val pulses = LinkedBlockingQueue<Pulse>()

    val currentPulses: Array<Pulse> get() = pulses.toTypedArray()

    fun submit(pulse: Pulse) {
        pulses.add(pulse)
    }

    /** academy: whether [a] runs before [b] in a tick (a duel's hit order): pulses run in the queue's order and each goes back
     *  to its end, so two that stay keep the order they were started in. A stopped pulse still queued does not count. */
    fun runsBefore(a: Pulse, b: Pulse): Boolean {
        for (p in pulses) { if (p === a && a.isRunning) return true; if (p === b && b.isRunning) return false }
        return false
    }

    fun updateAll() {
        val pulseCount = pulses.size

        var totalTimeBotPulses = 0
        var totalTimeOtherPulses = 0
        platform.live.TickTimes.part("path_prefetch") { core.game.interaction.PathPrefetch.prefetch(pulses) } // academy: the walks' paths found on all cores first
        for (i in 0 until pulseCount) {
            val pulse = pulses.take()

            val elapsedTime = measure {
                val rolls = platform.rl.Rolls.resume(pulse.rolls) // academy: started in a chamber's own rolls, run in them
                try {
                    if (!pulse.update() && pulse.isRunning) {
                        pulses.add(pulse)
                    }
                } catch (e: Exception) {
                    log(this::class.java, Log.ERR,  "Pulse execution error. Stack trace below.")
                    e.printStackTrace()
                } finally { platform.rl.Rolls.exit(rolls) }
            }

            var pulseName = pulse::class.java.name

            if (pulse is GeneralBotCreator.BotScriptPulse || pulseName.contains("ScriptAPI")) {
                totalTimeBotPulses += elapsedTime.toInt()
            } else {
                totalTimeOtherPulses += elapsedTime.toInt()
            }

            Grafana.addPulseLength (pulseName, elapsedTime.toInt())
            Grafana.countPulse (pulseName)

            notifyIfTooLong(pulse, elapsedTime)
        }

        core.game.interaction.PathPrefetch.clear()
        Grafana.botPulseTime = totalTimeBotPulses // academy: always, for /metrics' tick phases (platform.live.TickTimes)
        Grafana.otherPulseTime = totalTimeOtherPulses
    }

    private fun measure(logic: () -> Unit): Long {
        val startTime = System.currentTimeMillis()

        logic()

        return System.currentTimeMillis() - startTime
    }

    private fun notifyIfTooLong(pulse: Pulse, elapsedTime: Long) {
        if (elapsedTime >= 100) {
            if (pulse is GeneralBotCreator.BotScriptPulse) {
                log(this::class.java, Log.WARN,  "CRITICALLY long bot-script tick - ${pulse.botScript.javaClass.name} took $elapsedTime ms")
            } else {
                log(this::class.java, Log.WARN,  "CRITICALLY long running pulse - ${pulse.javaClass.name} took $elapsedTime ms")
            }
        } else if (elapsedTime >= 30) {
            if (pulse is GeneralBotCreator.BotScriptPulse) {
                log(this::class.java, Log.WARN,  "Long bot-script tick - ${pulse.botScript.javaClass.name} took $elapsedTime ms")
            } else {
                log(this::class.java, Log.WARN,  "Long running pulse - ${pulse.javaClass.name} took $elapsedTime ms")
            }
        }
    }
}

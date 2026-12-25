package core.game.worldevents.holiday

import content.event.holiday.Holiday
import content.event.holiday.Seasons
import content.event.random.RandomEventNPC
import content.event.random.RandomEventPlaces
import core.ServerConstants
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.system.command.Privilege
import core.game.system.timer.PersistTimer
import core.game.world.map.zone.ZoneRestriction
import core.game.world.repository.Repository
import core.tools.RandomFunction
import core.tools.colorize
import core.tools.minutesToTicks
import org.json.simple.JSONObject
import java.time.LocalDate
import java.time.Month

class HolidayRandoms() : PersistTimer(0, "holiday", isAuto = true), Commands {
    var paused = false
    var nextRandom: HolidayRandomEvents? = null
    var currentHoliday: String? = null
    val halloweenStartDate = LocalDate.of(platform.clock.GameClock.localDate().year, Month.OCTOBER, 17) // academy: game clock
    val halloweenEndDate = LocalDate.of(platform.clock.GameClock.localDate().year, Month.NOVEMBER, 7) // academy: game clock
    val christmasStartDate = LocalDate.of(platform.clock.GameClock.localDate().year, Month.DECEMBER, 1) // academy: game clock
    val christmasEndDate = LocalDate.of(platform.clock.GameClock.localDate().year, Month.DECEMBER, 31) // academy: game clock

    override fun run(entity: Entity): Boolean {
        if (entity !is Player) return false

        setNextExecution()

        if (!canSpawn(entity)) {
            delayNextExecution()
            return true
        }

        if (Seasons.on && nextRandom == null) { // academy: the season now, whatever it was at login; none has visitors but these two
            currentHoliday = checkIfHoliday()
            if (currentHoliday != "halloween" && currentHoliday != "christmas") return true
        }
        val eventSelection = rollEventPool()
        val eventNpc = eventSelection.npc.create(entity)
        if (eventNpc.spawnLocation == null) {
            entity.debug("[HolidayRandom] Attempted to spawn random, but spawnLoc was null.")
            delayNextExecution()
            return true
        }

        eventNpc.init()
        setAttribute(entity, EVENT_NPC, eventNpc)
        setAttribute(eventNpc, EVENT_NPC, eventNpc)
        entity.debug("[HolidayRandom] Fired ${eventSelection.name}.")
        return true
    }

    override fun onRegister(entity: Entity) {
        // academy: Hallowe'en's gift is SeasonListener's: a saved timer registers before what the account has earned is read
        if (Seasons.on) { // academy: kept all year, so a season that begins while they play brings its visitors
            if (entity !is Player || entity.isArtificial) entity.timers.removeTimer(this)
            else if (runInterval == 0) setNextExecution()
            return
        }
        if (entity !is Player || entity.isArtificial || !ServerConstants.HOLIDAY_EVENT_RANDOMS) {
            entity.timers.removeTimer(this)
            return
        }

        val player = entity.asPlayer()
        when (checkIfHoliday()) {
            "halloween" -> {
                sendMessage(player, colorize("%OA chill goes down your spine..."))
                currentHoliday = "halloween"
            }
            "christmas" -> {
                sendMessage(player, colorize("%GHappy Holidays."))
                currentHoliday = "christmas"
            }
            "none" -> player.timers.removeTimer(this)
        }

        if (runInterval == 0)
            setNextExecution()
    }

    fun checkIfHoliday(): String {
        if (Seasons.on) return Seasons.active()?.name?.lowercase() ?: "none"
        val currentDate = platform.clock.GameClock.localDate() // academy: game clock
        if ((!currentDate.isBefore(halloweenStartDate) && !currentDate.isAfter(halloweenEndDate)) || ServerConstants.FORCE_HALLOWEEN_EVENTS)
            return "halloween"

        if ((!currentDate.isBefore(christmasStartDate) && !currentDate.isAfter(christmasEndDate)) || ServerConstants.FORCE_CHRISTMAS_EVENTS)
            return "christmas"

        return "none"
    }

    override fun save(root: JSONObject, entity: Entity) {
        root["ticksRemaining"] = (nextExecution - getWorldTicks()).toString()
    }

    override fun parse(root: JSONObject, entity: Entity) {
        runInterval = (root["ticksRemaining"]?.toString()?.toIntOrNull() ?: 0)
        nextExecution = getWorldTicks() + runInterval
    }

    private fun canSpawn(entity: Entity) : Boolean {
        if (platform.relay.Crossing.leaving) return false // academy: it would keep its player from the next server
        if (entity.zoneMonitor.isRestricted(ZoneRestriction.RANDOM_EVENTS) || getAttribute<RandomEventNPC?>(entity, "re-npc", null) != null)
            return false

        val current = getAttribute<HolidayRandomEventNPC?>(entity, EVENT_NPC, null)
        if (current != null)
            return false

        if (paused || entity.inCombat())
            return false

        if (entity is Player && content.minigame.Minigames.at(entity)) return false // academy: nor in a minigame
        // academy: not in a quest's or a private place, not at a bank
        if (Seasons.on && entity is Player && (!Seasons.person(entity) || entity.bank.isOpen || RandomEventPlaces.blocked(entity)))
            return false

        return true
    }

    private fun delayNextExecution() {
        runInterval = 50
        nextExecution = getWorldTicks() + runInterval

    }

    private fun setNextExecution() {
        runInterval = RandomFunction.random(MIN_DELAY_TICKS, MAX_DELAY_TICKS + 1)
        nextExecution = getWorldTicks() + runInterval
    }

    private fun rollEventPool() : HolidayRandomEvents {
        if (nextRandom != null) {
            val result = nextRandom!!
            nextRandom = null
            return result
        }
        return when (currentHoliday) {
            "halloween" -> HolidayRandomEvents.getHolidayRandom("halloween")
            "christmas" -> HolidayRandomEvents.getHolidayRandom("christmas")
            else -> throw Exception("Invalid event type!")
        }
    }

    override fun defineCommands() {
        define("hrevent", Privilege.ADMIN, "::hrevent [-p] <lt>player name<gt> [-e <lt>event name<gt>]", "Spawns a holiday random event for the target player.<br>Optional -e parameter to pass a specific event.") { player, args ->
            if (args.size == 1) {
                val possible = HolidayRandomEvents.values()
                for (event in possible) {
                    notify(player, event.name.lowercase())
                }
                return@define
            }

            val arg = parseCommandArgs(args.joinToString(" "))
            val target = Repository.getPlayerByName(arg.targetPlayer)

            if (getTimer<HolidayRandoms>(player) == null)
                reject(player, "No holiday random events are active. To force a holiday's random events use ::forcehrevents")

            if (target == null)
                reject(player, "Unable to find user ${arg.targetPlayer}.")

            forceEvent(target!!, arg.targetEvent)
        }

        define("forcehrevents", Privilege.ADMIN, "::forcehrevents [eventname]", "Force enable holiday random events.") { player, args ->
            if (args.size == 1) {
                notify(player, if (Seasons.on) "Holidays: halloween, christmas, easter, aprilfools" else "Holidays: halloween, christmas, aprilfools")
                return@define
            }
            val event = args[1]
            if (Seasons.on && event != "aprilfools") { // academy: a whole season, over the calendar's
                val season = Holiday.Season.values().firstOrNull { it.name.equals(event, true) }
                if (season == null) reject(player, "Invalid event!")
                force(season)
                notify(player, "${Seasons.title(season!!)} is on until ::stophrevents or a restart.")
                for (p in Repository.players) if (Seasons.person(p)) Seasons.greet(p, season)
                return@define
            }
            if (checkIfHoliday() != "none")
                reject(player, "Holiday randoms are already enabled: ${checkIfHoliday()}. Use ::stophrevents first.")
            ServerConstants.HOLIDAY_EVENT_RANDOMS = true
            when (event) {
                "halloween" -> {
                    ServerConstants.FORCE_HALLOWEEN_EVENTS = true
                    for (p in Repository.players) {
                        if (getTimer<HolidayRandoms>(p) != null || p.isArtificial) {
                            continue
                        }
                        notify(p, colorize("%RHalloween Randoms are now enabled!"))
                        registerTimer(p, HolidayRandoms())
                    }
                }
                "christmas" -> {
                    ServerConstants.FORCE_CHRISTMAS_EVENTS = true
                    for (p in Repository.players) {
                        if (getTimer<HolidayRandoms>(p) != null || p.isArtificial) {
                            continue
                        }
                        notify(p, colorize("%GChristmas Randoms are now enabled!"))
                        registerTimer(p, HolidayRandoms())
                    }
                }
                "aprilfools" -> {
                    ServerConstants.FORCE_APRIL_FOOLS = true
                    for (p in Repository.players) {
                        notify(p, colorize("%GApril Fools is now active!"))
                    }
                }
                else -> reject(player, "Invalid event!")
            }
        }

        define("stophrevents", Privilege.ADMIN, "::stophrevents", "Stops all holiday random events.") { player, _ ->
            if (Seasons.on) {
                force(null)
                notify(player, "Back to the calendar: ${Seasons.active()?.let { Seasons.title(it) } ?: "no holiday"}.")
                return@define
            }
            if (checkIfHoliday() == "none" || !ServerConstants.HOLIDAY_EVENT_RANDOMS)
                reject(player, "No holiday random events are currently active.")
            ServerConstants.HOLIDAY_EVENT_RANDOMS = false
            ServerConstants.FORCE_HALLOWEEN_EVENTS = false
            ServerConstants.FORCE_CHRISTMAS_EVENTS = false
            for (p in Repository.players) {
                if (getTimer<HolidayRandoms>(p) == null) {
                    continue
                }
                removeHolidayTimer(p)
                notify(p, "Holiday random events are now disabled!")
            }
        }
    }

    data class CommandArgs (val targetPlayer: String, val targetEvent: HolidayRandomEvents?)

    companion object {
        const val EVENT_NPC = "holiday-npc"
        val MIN_DELAY_TICKS = minutesToTicks(30)
        val MAX_DELAY_TICKS = minutesToTicks(90)

        /** academy: whether Hallowe'en is on with the seasons off: by the calendar, or forced. */
        fun halloween() = ServerConstants.FORCE_HALLOWEEN_EVENTS || Holiday.season() == Holiday.Season.HALLOWEEN

        /** academy: puts [season] on over the calendar's, or with null leaves it to the calendar ([Seasons.active]). */
        fun force(season: Holiday.Season?) {
            ServerConstants.FORCE_HALLOWEEN_EVENTS = season == Holiday.Season.HALLOWEEN
            ServerConstants.FORCE_CHRISTMAS_EVENTS = season == Holiday.Season.CHRISTMAS
            ServerConstants.FORCE_EASTER_EVENTS = season == Holiday.Season.EASTER
        }

        fun terminateEventNpc (player: Player) {
            getEventNpc(player)?.terminate()
        }

        fun getEventNpc (player: Player) : HolidayRandomEventNPC? {
            return getAttribute<HolidayRandomEventNPC?>(player, EVENT_NPC, null)
        }

        fun pause (player: Player) {
            val timer = getTimer<HolidayRandoms>(player) ?: return
            timer.paused = true
        }

        fun unpause (player: Player) {
            val timer = getTimer<HolidayRandoms>(player) ?: return
            timer.paused = false
        }

        fun removeHolidayTimer (player: Player) {
            val timer = getTimer<HolidayRandoms>(player) ?: return
            removeTimer(player, timer)
        }

        fun forceEvent (player: Player, event: HolidayRandomEvents? = null) {
            val timer = getTimer<HolidayRandoms>(player) ?: return
            timer.nextExecution = getWorldTicks()
            timer.nextRandom = event
        }

        fun parseCommandArgs (args: String, commandName: String = "hrevent") : CommandArgs {
            val tokens = args.split(" ")
            val modeTokens = arrayOf("-p", "-e")

            var userString = ""
            var eventString = ""
            var lastMode = "-p"

            for (token in tokens) {
                when (token) {
                    commandName -> continue
                    in modeTokens -> lastMode = token
                    else -> when (lastMode) {
                        "-p" -> userString += "$token "
                        "-e" -> eventString += "$token "
                    }
                }
            }

            val username = userString.trim().lowercase().replace(" ", "_")
            val eventName = eventString.trim().uppercase().replace(" ", "_")

            var event: HolidayRandomEvents? = null

            try { event = HolidayRandomEvents.valueOf(eventName) } catch (_: Exception) {}

            return CommandArgs(username, event)
        }
    }
}
package content.minigame.clanwars

import content.skill.summoning.Familiar
import content.skill.summoning.Pet
import core.ServerConstants
import core.api.setVarc
import core.api.setVarp
import core.game.activity.ActivityPlugin
import core.game.component.Component
import core.game.interaction.Option
import core.game.interaction.OptionHandler
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.impl.PulseManager
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.communication.ClanRepository
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.RegionZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.impl.MultiwayCombatZone
import core.game.world.update.flag.chunk.AnimateObjectUpdateFlag
import core.game.world.update.flag.context.Animation
import core.plugin.Initializable
import core.plugin.Plugin

/**
 * A clan war, as the Challenge Hall ran it after the 9 September 2008 update: the challenger's clan (south) against
 * the challenged clan (north) on a copy of the [ClanWarSettings.arena] they agreed, for its [ClanWarSettings.victory].
 * Both leaders go straight in; the rest of each clan has the countdown (two minutes) to step through the purple portal,
 * up to the [ClanWarSettings.size] a side they agreed (anyone over that watches from the viewing room).
 * Nobody may attack before the battle begins (on Clan Wars Classic the spiked wall falls then). A fighter who dies is
 * knocked out to its side's viewing room, or in a run-in war back to its start; items are always kept.
 *
 * The war's overlay (265) and result scroll (790) are the cache's own and read client variables: varcs 261/262 each
 * side's fighters, 263/264 their kills, 260 the battle under way, 270 the countdown's seconds (then the time limit's
 * minutes), 268 the result; varp 1305 the kill target and time limit (varbits 5280, 5281).
 */
@Initializable
class ClanWarsActivityPlugin(val settings: ClanWarSettings = ClanWarSettings(ClanWarsArena.CLASSIC, ClanWarsVictory.KNOCK_OUT)) :
    ActivityPlugin("Clan wars", true, false, true) {

    /** the challenger's clan [0] (south) and the challenged clan [1] (north) */
    val clans = arrayOfNulls<ClanRepository>(2)
    val fighters = arrayOf(ArrayList<Player>(), ArrayList<Player>())
    /** the two who agreed the war: each fights whatever the size */
    val leaders = arrayOfNulls<Player>(2)
    val viewers = ArrayList<Player>()
    val kills = IntArray(2)
    /** academy: this war on the spectator page's fights and in its result line (platform.live.Games) */
    val id = platform.live.Games.newId("clan_wars")
    var started = false; private set
    var ended = false; private set
    /** academy: the war's end as platform.rl.ClanWarsRl reads it: the side that won (null a draw or an abort) and each
     *  side's fighters when it ended */
    var winner: Int? = null; private set
    val standing = IntArray(2)
    /** academy: the fighters knocked out, in the order they went (platform.rl.ClanWarsRl's) */
    val knockedOut = ArrayList<Player>()
    private var ticks = 0
    private var pulse: Pulse? = null
    private val countdown = (countdownSeconds * 1000L / ServerConstants.TICK_MS).toInt()
    private val perSecond = (1000L / ServerConstants.TICK_MS).toInt().coerceAtLeast(1)
    private val timeLimit = (settings.victory.minutes * 60_000L / ServerConstants.TICK_MS).toInt()

    override fun configure() {
        val arena = settings.arena
        val regions = DynamicRegion.create(arena.copy)
        setRegionBase(regions)
        val multi = arena.multi?.let { RegionZone(MultiwayCombatZone.getInstance(), it.moved(arena.copy, base)) }
        for (r in regions) {
            if (multi != null) r.regionZones.add(multi)
            r.setRegionTimeOut(250)
            r.setMusicId(442)
        }
    }

    /** A tile of [box] (the original map's) on this war's copy. */
    fun at(box: ZoneBorders): Location {
        val b = box.moved(settings.arena.copy, base)
        for (i in 0 until 20) {
            val l = b.randomLoc
            if (RegionManager.isTeleportPermitted(l)) return l
        }
        return Location.create(b.southWestX, b.southWestY, b.plane)
    }

    /** The original map's [box] on this war's copy. */
    fun box(box: ZoneBorders) = box.moved(settings.arena.copy, base)

    /** [player] challenged [args]\[0\]'s clan, which accepted. */
    override fun start(player: Player, login: Boolean, vararg args: Any): Boolean {
        val other = args[0] as Player
        clans[0] = player.communication.clan
        clans[1] = other.communication.clan
        leaders[0] = player; leaders[1] = other
        for (c in clans) {
            c!!.clanWar = this
            for (e in c.players) {
                val p = e.player ?: continue
                if (p === player || p === other || !p.location.withinDistance(HALL_CENTRE, 128)) continue
                p.sendMessage("<col=ff0000>Your clan has been challenged to a clan war!")
                p.sendMessage("<col=ff0000>Step through the purple portal in the Challenge Hall.")
                p.sendMessage("<col=ff0000>Battle will commence in ${countdownSeconds / 60} minutes.")
            }
        }
        if (countdown > 0) buildWall() // a war with no countdown (platform.rl.ClanWarsRl's) has no wall to fall
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean = tick()
        }.also { pulse = it })
        join(player)
        join(other)
        for (p in listOf(player, other)) p.sendMessage("The war is on ${settings.arena.title}: ${settings.victory.title}, ${settings.sizeTitle.lowercase()}.")
        return true
    }

    /** the tick each side was first seen with no fighter in the arena (-1: it has some), and the same for people */
    private val emptySince = intArrayOf(-1, -1)
    private var hadPerson = false
    private var noPersonSince = -1

    /**
     * Rule M3: nobody holds a war (and the clan in it) hostage. A side with no fighter in the arena, person or bot,
     * for [ABANDON_SECONDS] loses to the other; a war whose people have all gone, leaving only bots, ends the same
     * way after as long (to the side still fielding fighters, else a draw).
     */
    private fun checkAbandoned(): Boolean {
        val limit = (ABANDON_SECONDS * 1000L / ServerConstants.TICK_MS).toInt()
        for (side in 0..1) {
            if (fighters[side].isNotEmpty()) { emptySince[side] = -1; continue }
            if (emptySince[side] < 0) emptySince[side] = ticks
            if (ticks - emptySince[side] >= limit) {
                if (fighters[1 - side].isEmpty()) finish(null, 1, 1) else finish(1 - side, 4, 8)
                return true
            }
        }
        if ((fighters[0] + fighters[1] + viewers).any { !it.isArtificial }) { hadPerson = true; noPersonSince = -1 }
        else if (hadPerson) {
            if (noPersonSince < 0) noPersonSince = ticks
            if (ticks - noPersonSince >= limit) {
                val a = fighters[0].isNotEmpty(); val b = fighters[1].isNotEmpty()
                if (a == b) finish(null, 2, 2) else finish(if (a) 0 else 1, 4, 8)
                return true
            }
        }
        return false
    }

    private fun tick(): Boolean {
        if (ended) return true
        ticks++
        if (checkAbandoned()) return true
        if (!started) {
            if (ticks >= countdown) begin()
            // the overlay's countdown reads a client variable: it is sent every second, or it never moved
            else if (ticks % perSecond == 0) sendGameData()
            return ended
        }
        if (timeLimit > 0) {
            val left = timeLimit - (ticks - countdown)
            if (left <= 0) { timeUp(); return true }
            if (left % (60_000 / ServerConstants.TICK_MS).toInt() == 0) sendGameData()
        }
        return ended
    }

    /** academy: the battle begun now, the countdown skipped (platform.rl.ClanWarsRl: every fighter already in). */
    fun beginNow() {
        if (started || ended) return
        ticks = countdown
        begin()
    }

    private fun begin() {
        started = true
        lowerWall()
        for (side in 0..1) for (p in fighters[side]) p.sendMessage("<col=ff0000>The battle has begun!")
        sendGameData()
        if (!settings.victory.runIns) checkKnockOut()
    }

    private fun timeUp() {
        when {
            kills[0] > kills[1] -> finish(0, 6, 10)
            kills[1] > kills[0] -> finish(1, 6, 10)
            else -> finish(null, 2, 2)
        }
    }

    private fun checkKnockOut() {
        if (!started || ended) return
        val a = fighters[0].isEmpty(); val b = fighters[1].isEmpty()
        when {
            a && b -> finish(null, 1, 1)
            a -> finish(1, 4, 8)
            b -> finish(0, 4, 8)
        }
    }

    /**
     * Ends the war: [winner] the side that won (null a draw or an abort), [winCode] and [loseCode] what the result
     * scroll says to each side. Everyone in it goes back to the Challenge Hall with the scroll; clan members elsewhere
     * hear in chat.
     */
    fun finish(winner: Int?, winCode: Int, loseCode: Int) {
        if (ended) return
        ended = true
        this.winner = winner
        for (side in 0..1) standing[side] = fighters[side].size
        pulse?.stop()
        // and anyone of either clan still standing in the arena, on no list: nobody is left behind in a finished war
        val arena = box(settings.arena.copy)
        val strays = clans.filterNotNull().flatMap { c -> c.players.mapNotNull { it.player } }.filter { it.isActive && arena.insideBorder(it.location.x, it.location.y) }
        val inWar = (fighters[0] + fighters[1] + viewers + strays).distinct()
        // academy: the war's result on the spectator page's rail: the clans, the kills, the winner
        clans.map { it?.name ?: "" }.let { names ->
            platform.live.Games.result("clan_wars", id, if (winner == null) "${names[0]} and ${names[1]} ended their war with no winner, ${kills[0]} kills to ${kills[1]}"
                else "${names[winner]} won the war against ${names[1 - winner]}, ${kills[winner]} kills to ${kills[1 - winner]}",
                names, kills.toList(), winner?.let { names[it] }, fighters[0] + fighters[1])
        }
        fighters.forEach { it.clear() }
        viewers.clear()
        for (side in 0..1) {
            val clan = clans[side] ?: continue
            clan.clanWar = null
            val won = winner == side
            for (e in clan.players.toList()) { // a member told the result may leave the chat (a bot going home)
                val p = e.player ?: continue
                if (p in inWar) continue
                p.sendMessage(if (winner == null) "Your clan's war ended in a draw." else if (won) "Your clan has triumphed in battle." else "Your clan was defeated.")
            }
        }
        for (p in inWar) {
            val side = sideOf(p)
            val won = winner != null && winner == side
            PulseManager.cancelDeathTask(p)
            p.unlock()
            p.fullRestore()
            p.properties.teleportLocation = leaveLocation()
            setVarc(p, 268, if (winner == null) winCode else if (won) winCode else loseCode)
            p.interfaceManager.open(Component(RESULT))
            p.sendMessage(if (winner == null) "It's a draw." else if (won) "Your clan is victorious!" else "Your clan has been defeated.")
        }
        removeWall()
    }

    fun sideOf(p: Player): Int? = clans.indexOfFirst { it != null && it === p.communication.clan }.takeIf { it >= 0 }

    /** The overlay's numbers for everyone in the war. */
    fun sendGameData() {
        for (p in fighters[0] + fighters[1] + viewers) sendGameData(p)
    }

    fun sendGameData(p: Player) {
        val me = sideOf(p) ?: 0
        val them = 1 - me
        setVarp(p, 1305, settings.victory.code or (settings.victory.timeCode shl 4))
        setVarc(p, 271, 0)
        setVarc(p, 261, fighters[me].size)
        setVarc(p, 262, fighters[them].size)
        setVarc(p, 263, kills[me])
        setVarc(p, 264, kills[them])
        setVarc(p, 270, if (!started) ((countdown - ticks).coerceAtLeast(0) * ServerConstants.TICK_MS / 1000).toInt()
            else ((timeLimit - (ticks - countdown)).coerceAtLeast(0) * ServerConstants.TICK_MS / 60_000).toInt())
        setVarc(p, 260, if (started) 1 else 0)
    }

    override fun teleport(e: Entity, type: Int, node: Node?): Boolean {
        if (type != -1 && type != 2 && e is Player) {
            e.sendMessage("You can't teleport away from a war.")
            return false
        }
        return true
    }

    override fun enter(e: Entity): Boolean {
        if (e is Player) {
            e.interaction.set(ATTACK_OPTION)
            e.interaction.remove(Option._P_ASSIST)
            e.skullManager.isSkullCheckDisabled = true
            e.skullManager.isWilderness = true
            e.interfaceManager.openOverlay(Component(OVERLAY))
            CallerHud.show(e) // academy: the caller set with Calladin
        } else if (e is Familiar && e !is Pet && e.isCombatFamiliar) {
            e.transform(e.originalId + 1)
        }
        return super.enter(e)
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player) {
            e.interfaceManager.closeOverlay()
            e.interaction.remove(ATTACK_OPTION)
            val wasFighter = fighters.any { it.remove(e) }
            viewers.remove(e)
            e.skullManager.isSkullCheckDisabled = false
            e.skullManager.isWilderness = false
            if (logout) e.location = leaveLocation()
            if (!ended) {
                sendGameData()
                if (wasFighter && !settings.victory.runIns) checkKnockOut()
            }
        } else if (e is Familiar && e !is Pet && e.isCombatFamiliar) {
            e.reTransform()
        }
        return super.leave(e, logout)
    }

    override fun death(e: Entity, killer: Entity?): Boolean {
        if (e !is Player) return false
        val side = sideOf(e) ?: return false
        if (e in fighters[side] && started) {
            kills[1 - side]++
            val target = settings.victory.kills
            if (target > 0 && kills[1 - side] >= target) {
                fighters[side].remove(e)
                finish(1 - side, 5, 9)
                return true
            }
        }
        if (settings.victory.runIns && !ended) {
            e.properties.teleportLocation = platform.rl.Rolls.with(e) { at(if (side == 0) settings.arena.southStart else settings.arena.northStart) } // academy: an RL war's own rolls (platform.rl.ClanWarsRl)
            sendGameData()
        } else {
            enterViewingRoom(e)
        }
        return true
    }

    /** Out of the fight, into its side's viewing room: a knock-out war's dead, and anyone too late for one. */
    fun enterViewingRoom(player: Player) {
        val side = sideOf(player) ?: return
        val wasFighter = fighters[side].remove(player)
        if (wasFighter && started) knockedOut.add(player)
        if (player !in viewers) viewers.add(player)
        player.properties.teleportLocation = platform.rl.Rolls.with(player) { at(if (side == 0) settings.arena.southView else settings.arena.northView) } // academy: an RL war's own rolls (platform.rl.ClanWarsRl)
        sendGameData()
        if (wasFighter) checkKnockOut()
    }

    override fun continueAttack(e: Entity, target: Node, style: CombatStyle?, message: Boolean): Boolean {
        val a = if (e is Familiar) e.owner else e
        val t = if (target is Familiar) target.owner else target
        if (a is Player && t is Player) {
            if (!started) {
                if (message) a.sendMessage("The war hasn't started yet.")
                return false
            }
            val mine = sideOf(a) ?: return false
            if (a !in fighters[mine]) return false
            val theirs = sideOf(t)
            if (theirs == mine) {
                if (message) a.sendMessage("You can only attack players in a different clan.")
                return false
            }
            if (theirs == null || t !in fighters[theirs]) {
                if (message) a.sendMessage("You can't attack this player.")
                return false
            }
        }
        return true
    }

    override fun interact(e: Entity, target: Node, option: Option): Boolean {
        if (target is Scenery && target.id in ClanWarsArena.EXITS) {
            e.properties.teleportLocation = leaveLocation()
            return true
        }
        return false
    }

    override fun fireEvent(identifier: String, vararg args: Any): Any? {
        when (identifier) {
            "join" -> { join(args[0] as Player); return true }
            "leavefc" -> { (args[0] as Player).properties.teleportLocation = leaveLocation(); return true }
        }
        return null
    }

    /** Through the purple portal: to its side's start, or once a knock-out war has begun, to the viewing room. */
    fun join(player: Player) {
        if (ended) return
        val side = sideOf(player) ?: return
        if (player in fighters[side]) return
        if (started && !settings.victory.runIns) {
            player.sendMessage("The battle has already begun; you can only watch.")
            enterViewingRoom(player)
            return
        }
        val cap = settings.size
        if (cap > 0 && fighters[side].size >= cap) {
            // rule M4: while the sides are forming a person takes the place of a bot on their side (never its leader's)
            val bot = if (!player.isArtificial && !started) fighters[side].lastOrNull { it.isArtificial && it !== leaders[side] } else null
            if (bot == null) {
                player.sendMessage("Your clan's ${if (cap == 1) "place is" else "$cap places are"} taken; you can only watch.")
                enterViewingRoom(player)
                return
            }
            enterViewingRoom(bot)
        }
        viewers.remove(player)
        fighters[side].add(player)
        player.properties.teleportLocation = at(if (side == 0) settings.arena.southStart else settings.arena.northStart)
        sendGameData()
    }

    // ---- the spiked wall ---------------------------------------------------------------------------------------

    /**
     * Every arena starts with a wall across its middle that falls when the countdown ends, so the clans form up on
     * their own halves: Clan Wars Classic's own line, and on the other maps the row midway between the two starts,
     * over every tile of it that can be stood on.
     */
    private val wallTiles: List<Location> by lazy {
        val a = settings.arena
        if (a.wall) return@lazy (5 until 54).map { base.transform(it, 64, 0) }
        val y = (a.southStart.northEastY + a.northStart.southWestY) / 2
        val span = a.multi ?: a.copy
        val row = ZoneBorders(span.southWestX, y, span.northEastX - (if (a.multi == null) 1 else 0), y).moved(a.copy, base)
        (row.southWestX..row.northEastX).map { Location.create(it, row.southWestY, 0) }.filter { RegionManager.isTeleportPermitted(it) && RegionManager.getObject(it) == null }
    }
    private fun wallTiles() = wallTiles

    private fun buildWall() {
        for ((i, l) in wallTiles().withIndex()) SceneryBuilder.add(Scenery(28174 + (i + 1) % 3, l))
    }

    private fun lowerWall() {
        for (l in wallTiles()) {
            val o = RegionManager.getObject(l) ?: continue
            val anim = Animation.create(7386 + (o.id - 28174) % 3)
            anim.setObject(o)
            RegionManager.getRegionChunk(l).flag(AnimateObjectUpdateFlag(anim))
        }
        GameWorld.Pulser.submit(object : Pulse(5) {
            override fun pulse(): Boolean { removeWall(); return true }
        })
    }

    private fun removeWall() {
        for (l in wallTiles()) RegionManager.getObject(l)?.takeIf { it.id in 28174..28176 }?.let { SceneryBuilder.remove(it) }
    }

    override fun getSpawnLocation(): Location? = null

    override fun newInstance(p: Player?): ActivityPlugin =
        ClanWarsActivityPlugin(p?.getAttribute<ClanWarSettings>(SETTINGS, null) ?: ClanWarSettings(ClanWarsArena.CLASSIC, ClanWarsVictory.KNOCK_OUT))

    companion object {
        const val OVERLAY = 265
        const val RESULT = 790
        /** the challenger's attribute that carries the agreed settings into [newInstance] */
        const val SETTINGS = "clanwars:settings"
        val HALL_CENTRE: Location = Location.create(3272, 3682, 0)
        private val HALL_FLOOR = ZoneBorders(3266, 3675, 3277, 3692)

        /** seconds a side may have no fighter in the arena, or a war no person, before the war ends (rule M3) */
        const val ABANDON_SECONDS = 60

        /** seconds from the challenge to the battle (two minutes, as 2009's); tests shorten it */
        @JvmStatic var countdownSeconds = 120

        /** Somewhere on the Challenge Hall's floor. */
        @JvmStatic fun leaveLocation(): Location {
            for (i in 0 until 20) {
                val l = HALL_FLOOR.randomLoc
                if (RegionManager.isTeleportPermitted(l) && RegionManager.getObject(l) == null) return l
            }
            return HALL_CENTRE
        }

        private val ATTACK_OPTION: Option = Option("Attack", 0).setHandler(object : OptionHandler() {
            override fun handle(player: Player, node: Node, option: String): Boolean {
                player.properties.combatPulse.attack(node)
                return true
            }
            override fun isWalk(): Boolean = false
            override fun isDelayed(player: Player): Boolean = false
            override fun newInstance(arg: Any?): Plugin<Any> = this
        })
    }
}

package content.minigame.fistofguthix

import content.minigame.fistofguthix.FistOfGuthix as Fog
import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.interaction.Option
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneRestriction
import core.tools.RandomFunction
import core.tools.ticksPerMinute

/**
 * One game between two players: two rounds, each player the hunted once. The hunted takes a stone of power from a
 * dispenser and wields it; every [FogRules.PACKET_TICKS] the stone gathers a packet of charges by the hunted's distance
 * from the Fist, drains their attack and defence by as much, and every sixth packet hurts them. The round ends when the
 * hunted dies, reaches [FogRules.MAX_CHARGES], or time runs out; after the second the one who stored more charges wins.
 */
class FogMatch(val first: Player, val second: Player, roundLength: Int? = null, stallLength: Int? = null) {
    enum class Phase { COUNTDOWN, PLAYING, BREAK, OVER }

    /** The result once the match is over, for whoever wants to read it (the tests, the bots). */
    class Result(val winner: Player?, val tokens: Map<Player, Int>, val rating: Map<Player, Int>, val forfeit: Player?)

    val players get() = listOf(first, second)
    var round = 0
    lateinit var hunted: Player
    lateinit var hunter: Player
    var phase = Phase.COUNTDOWN
    /** ticks left in the countdown, round or break */
    var ticks = 0
    /** charges each player stored while they were the hunted */
    val charges = HashMap<Player, Int>().apply { put(first, 0); put(second, 0) }
    /** academy: this game on the spectator page's fights and in its result line (platform.live.Games) */
    val id = platform.live.Games.newId("fist_of_guthix")
    /** players who have had their turn as the hunted */
    private val turns = HashSet<Player>()
    var packets = 0
    var lastPacket = 0
    var sincePacket = 0; private set
    /** a round's length and a stall's, in ticks: the game's minutes at this world's tick, or what an RL task fixes (platform.rl.Fog: 2009's 0.6 s tick) */
    val roundLen = roundLength ?: (FogRules.ROUND_MINUTES * ticksPerMinute)
    private val stallLen = stallLength ?: (FogRules.STALL_MINUTES * ticksPerMinute)
    /** when a player last left a house, and when the hunted inside one was last hurt */
    private val leftHouse = HashMap<Player, Int>()
    private var houseHurt = 0
    /** the round's length in ticks, for the overlay's time bar */
    private var roundTicks = 1
    /** when the hunter last moved or swung, and when the hunted last held a stone: a round where either stalls ends early */
    private var hunterActive = 0
    private var huntedArmed = 0
    private var hunterAt: Location? = null
    var result: Result? = null

    fun opponent(p: Player) = if (p === first) second else first
    fun charges(p: Player) = charges[p] ?: 0
    fun inHouse(p: Player) = Fog.houseAt(p.location) != null
    fun holdsStone(p: Player) = p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.let { it.id in Fog.STONES } == true

    fun start() {
        for (p in players) {
            setAttribute(p, ATTR, this)
            registerLogoutListener(p, LOGOUT) { forfeit(it, true) }
        }
        // academy: an RL pair's draws come from its own generators (platform.rl.Rolls; nothing changes without them)
        platform.rl.Rolls.with(first) {
            val firstHunted = if (RandomFunction.random(2) == 0) first else second
            startRound(1, firstHunted)
        }
        submitWorldPulse(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (phase == Phase.OVER) return true
                platform.rl.Rolls.with(first) { tick() }
                return phase == Phase.OVER
            }
        })
    }

    private fun startRound(n: Int, huntedPlayer: Player) {
        round = n
        hunted = huntedPlayer
        hunter = opponent(huntedPlayer)
        turns.add(hunted)
        packets = 0; lastPacket = 0; sincePacket = 0; houseHurt = 0
        leftHouse.clear()
        val pair = Fog.DISPENSERS.random()
        val (a, b) = if (RandomFunction.random(2) == 0) pair else pair.second to pair.first
        place(hunted, Fog.startBeside(a))
        place(hunter, Fog.startBeside(b))
        for (p in players) {
            restore(p)
            lock(p, FogRules.COUNTDOWN_TICKS)
            openOverlay(p, Fog.ARENA_OVERLAY)
            setVarbit(p, Fog.VARBIT_ROLE, if (p === hunted) Fog.ROLE_HUNTED else Fog.ROLE_HUNTER)
            setVarbit(p, Fog.VARBIT_ROUND_PASSED, 0)
        }
        sendMessage(hunted, "Round $n: you are the hunted. Take a stone from the dispenser beside you and wield it to gather charges.")
        sendMessage(hunter, "Round $n: you are the hunter. Kill ${hunted.username} before they gather too many charges.")
        phase = Phase.COUNTDOWN
        ticks = FogRules.COUNTDOWN_TICKS
        shown.clear()
        overlays()
    }

    private fun place(p: Player, loc: Location) {
        p.properties.teleportLocation = loc
    }

    /** Every stat back to normal: boosts and drains gone, hitpoints, prayer and run energy full, poison cured. */
    private fun restore(p: Player) {
        p.skills.restore()
        p.skills.rechargePrayerPoints()
        p.settings.updateRunEnergy(-100.0)
        curePoison(p)
        p.prayer.reset()
    }

    private fun tick() {
        when (phase) {
            Phase.COUNTDOWN -> {
                ticks--
                val word = when (ticks) { 3 -> "3"; 2 -> "2"; 1 -> "1"; 0 -> "Fight!"; else -> null }
                if (word != null) players.forEach { sendMessage(it, word) }
                if (ticks <= 0) {
                    phase = Phase.PLAYING
                    ticks = roundLen
                    roundTicks = ticks
                    hunterActive = core.game.world.GameWorld.ticks; huntedArmed = hunterActive; hunterAt = null
                    players.forEach { unlock(it) }
                    registerHintIcon(hunter, hunted)
                }
                overlays()
            }
            Phase.PLAYING -> {
                ticks--
                if (++sincePacket >= FogRules.PACKET_TICKS) { sincePacket = 0; packet() }
                houseTick()
                stallCheck()
                if (phase == Phase.PLAYING && ticks <= 0) endRound("Time is up.")
                if (phase == Phase.PLAYING) overlays()
            }
            Phase.BREAK -> {
                if (--ticks > 0) return
                if (round == 1) startRound(2, hunter) else finish(null)
            }
            Phase.OVER -> {}
        }
    }

    /** The stone's packet: charges by distance, the drain, and every sixth packet the hurt. Public for the tests. */
    fun packet() {
        if (phase != Phase.PLAYING || !holdsStone(hunted) || inHouse(hunted)) return
        val gained = FogRules.packet(Fog.distance(hunted.location))
        lastPacket = gained
        packets++
        charges[hunted] = (charges(hunted) + gained).coerceAtMost(FogRules.MAX_CHARGES)
        drain(hunted, gained)
        if (packets % FogRules.PACKETS_PER_HURT == 0) impact(hunted, FogRules.hurt(gained), ImpactHandler.HitsplatType.NORMAL)
        if (charges(hunted) >= FogRules.MAX_CHARGES) endRound("${hunted.username}'s stone is full.")
    }

    /** The Fist's power weakens whoever gathers it: attack, defence, ranged and magic, never strength (the max hit stays). */
    fun drain(p: Player, packet: Int) {
        val keep = 1.0 - FogRules.drain(packet)
        for (s in DRAINED) setTempLevel(p, s, maxOf(1, (p.skills.getStaticLevel(s) * keep).toInt()))
    }

    /** Inside a house the hunted gathers nothing and is hurt now and then. */
    private fun houseTick() {
        if (!inHouse(hunted)) { houseHurt = 0; return }
        if (++houseHurt % 15 == 0) impact(hunted, FogRules.HOUSE_DAMAGE, ImpactHandler.HitsplatType.NORMAL)
    }

    /**
     * A round can't hang on a player who stops playing: one whose hunter neither moves nor fights for
     * [FogRules.STALL_MINUTES], or whose hunted carries no stone for that long, ends early with the charges as they are.
     */
    private fun stallCheck() {
        val now = core.game.world.GameWorld.ticks
        val at = hunter.location
        if (at != hunterAt || hunter.properties.combatPulse.isAttacking || inHouse(hunted)) { hunterAt = at; hunterActive = now }
        if (holdsStone(hunted) || inHouse(hunted)) huntedArmed = now
        val limit = stallLen
        when {
            now - hunterActive >= limit -> endRound("${hunter.username} has stopped hunting, so the round ends early.")
            now - huntedArmed >= limit -> endRound("${hunted.username} has carried no stone for ${FogRules.STALL_MINUTES} minutes, so the round ends early.")
        }
    }

    /**
     * Why the barrier of a house stays shut to [p], or null if it opens. The houses are the hunted's shelter: the hunter
     * can't follow or see them inside. In 2009 a stone had to hold 10 charges before a house would take its bearer, and
     * a hunted fresh out of one had to wait a moment before the next.
     */
    fun canEnterHouse(p: Player): String? {
        if (phase != Phase.PLAYING) return "The houses are shut until the round begins."
        if (p !== hunted) return "The houses shelter only the hunted. Wait by the Fist for ${hunted.username} to come out."
        if (charges(p) < FogRules.HOUSE_MIN_CHARGES) return if (holdsStone(p))
            "The house only lets in a hunted whose stone holds ${FogRules.HOUSE_MIN_CHARGES} charges or more. Yours has ${charges(p)}: gather a few more first."
        else "The house only lets in a hunted whose stone holds ${FogRules.HOUSE_MIN_CHARGES} charges or more. Wield your stone of power and gather some first."
        val left = leftHouse[p]
        if (left != null && core.game.world.GameWorld.ticks - left < FogRules.HOUSE_COOLDOWN) return "You've only just left a house; the barrier won't let you back in so soon."
        return null
    }

    /** Ticks before [p] may enter a house again (0: it may). */
    fun houseCooldown(p: Player): Int = leftHouse[p]?.let { maxOf(0, FogRules.HOUSE_COOLDOWN - (core.game.world.GameWorld.ticks - it)) } ?: 0

    fun enteredHouse(p: Player) {
        impact(p, FogRules.HOUSE_DAMAGE, ImpactHandler.HitsplatType.NORMAL)
        p.isInvisible = true
        clearHintIcon(hunter)
        hunter.properties.combatPulse.stop()
    }

    fun leftHouse(p: Player) {
        leftHouse[p] = core.game.world.GameWorld.ticks
        p.isInvisible = false
        if (phase == Phase.PLAYING && p === hunted) registerHintIcon(hunter, hunted)
    }

    /** A warp between houses costs a little charge, and now and then misfires and drops the hunted outside, near the Fist. */
    fun warp(p: Player): Location {
        charges[p] = (charges(p) - (charges(p) * FogRules.WARP_COST).toInt()).coerceAtLeast(0)
        if (RandomFunction.random(FogRules.WARP_MISFIRE) == 0) {
            leftHouse(p)
            sendMessage(p, "The portal misfires!")
            return Fog.freeNear(Fog.FIST.transform(RandomFunction.random(-4, 5), RandomFunction.random(-4, 5), 0), 4)
        }
        val here = Fog.houseAt(p.location)
        val to = Fog.HOUSES.filter { it != here }.random()
        return to.transform(0, -1, 0)
    }

    private fun endRound(why: String) {
        if (phase != Phase.PLAYING && phase != Phase.COUNTDOWN) return
        phase = Phase.BREAK
        ticks = 5
        takeStone(hunted)
        clearHintIcon(hunter)
        hunted.isInvisible = false
        for (p in players) {
            p.properties.combatPulse.stop()
            sendMessage(p, why)
            sendMessage(p, "${if (p === hunted) "You" else hunted.username} stored ${charges(hunted)} charges.")
        }
        overlays()
    }

    private fun takeStone(p: Player) {
        for (c in listOf(p.equipment, p.inventory)) for (item in c.toArray()) if (item != null && item.id in Fog.STONES) c.remove(item)
        for (s in DRAINED) setTempLevel(p, s, p.skills.getStaticLevel(s))
    }

    /** The hunted's death ends the round; the hunter's sends them back to the rim. */
    fun died(p: Player): Location {
        if (phase == Phase.PLAYING && p === hunted) {
            endRound("${hunted.username} has been killed.")
            return Fog.freeNear(p.location, 4)
        }
        if (p === hunter) sendMessage(p, "You are sent back to the edge of the arena.")
        val far = Fog.DISPENSERS.flatMap { listOf(it.first, it.second) }.maxByOrNull { it.getDistance(hunted.location) }!!
        return Fog.startBeside(far)
    }

    /** Leaving early (a forfeit tunnel, a logout, any way out of the arena): the other player wins. */
    fun forfeit(p: Player, logout: Boolean = false) {
        if (phase == Phase.OVER) return
        val other = opponent(p)
        // the stayer is credited with the leaver's charges, and with some if they never had their turn
        var credit = charges(other) + charges(p)
        if (other !in turns || round == 1) credit = maxOf(credit, FogRules.FORFEIT_CREDIT)
        charges[other] = credit.coerceAtMost(FogRules.MAX_CHARGES)
        charges[p] = 0
        finish(p, logout)  // a logout is already walking the listeners, so leave() leaves the leaver's in place
    }

    /** Pays out and sends both players back to the lobby. */
    fun finish(forfeiter: Player?, logout: Boolean = false) {
        if (phase == Phase.OVER) return
        phase = Phase.OVER
        val a = charges(first); val b = charges(second)
        val winner = when { forfeiter != null -> opponent(forfeiter); a > b -> first; b > a -> second; else -> null }
        val tokens = HashMap<Player, Int>(); val rating = HashMap<Player, Int>()
        for (p in players) {
            val mine = charges(p); val theirs = charges(opponent(p))
            var t: Int; var r: Int
            when {
                p === forfeiter -> { t = 0; r = -FogRules.FORFEIT_RATING }
                winner == null -> { t = 1; r = -FogRules.TIE_RATING }
                p === winner -> { t = FogRules.winnerTokens(mine, p.skills.totalLevel); r = FogRules.ratingWon(mine - theirs) }
                else -> { t = FogRules.loserTokens(mine); r = -FogRules.ratingLost(theirs - mine) }
            }
            // a result against a bot moves the rating a quarter as much (toward zero; a win is still worth 1): rule A2
            if (opponent(p).isArtificial) r = FogRules.againstBot(r, p === winner)
            t = platform.scaling.Scaling.fogTokens(t) // academy: the preset's fog_tokens
            if (getAttribute(p, Fog.FORFEITED, false) && p !== forfeiter) { t /= 2; removeAttribute(p, Fog.FORFEITED) }
            if (p === forfeiter) setAttribute(p, Fog.FORFEITED, true)
            tokens[p] = t; rating[p] = r
            FogHiscores.rate(p, r)
            if (t > 0) addItemOrBank(p, Fog.TOKEN, t)
        }
        result = Result(winner, tokens, rating, forfeiter)
        platform.bots.minigames.fistofguthix.FistOfGuthixBots.ended(this) // academy: the RL bots' live check (rl_bots_fog)
        // academy: the game's result on the spectator page's rail: the charges each stored over the two rounds, the winner
        platform.live.Games.result("fist_of_guthix", id, when {
            forfeiter != null -> "${winner!!.username} won: ${forfeiter.username} forfeited in round $round"
            winner == null -> "${first.username} and ${second.username} tied, $a charges each"
            else -> "${winner.username} beat ${opponent(winner).username}, ${charges(winner)} charges to ${charges(opponent(winner))}"
        }, listOf(first.username, second.username), listOf(charges(first), charges(second)), winner?.username, players)
        for (p in players) {
            val r = rating.getValue(p); val t = tokens.getValue(p)
            val head = when { p === forfeiter -> "You forfeited the game."; forfeiter != null -> "${forfeiter.username} has forfeited the game. You win!"; winner == null -> "It's a tie!"; p === winner -> "You have won!"; else -> "You have lost." }
            sendMessage(p, "$head You stored ${charges(p)} charges, ${opponent(p).username} stored ${charges(opponent(p))}.")
            sendMessage(p, "You have ${if (r >= 0) "gained" else "lost"} ${Math.abs(r)} rating and been awarded $t Fist of Guthix token${if (t == 1) "" else "s"}${if (t > 0 && winner != p && forfeiter != p) " for good effort" else ""}.${if (opponent(p).isArtificial) " (Games against a bot move your rating a quarter as much.)" else ""}")
            leave(p, logout && p === forfeiter)
        }
        FogLobby.ended(this)
    }

    private fun leave(p: Player, logout: Boolean) {
        removeAttribute(p, ATTR)
        setVarbit(p, Fog.VARBIT_ROLE, 0)
        setVarbit(p, Fog.VARBIT_ROUND_PASSED, 0)
        if (!logout) clearLogoutListener(p, LOGOUT)
        takeStone(p)
        clearHintIcon(p)
        p.isInvisible = false
        p.properties.combatPulse.stop()
        FogLobby.takeGameItems(p)
        restore(p)
        unlock(p)
        closeOverlay(p)
        core.game.node.entity.combat.DeathTask.keepSafe(p, Fog.LOBBY_EXIT)
        if (logout) p.location = Fog.LOBBY_EXIT else p.properties.teleportLocation = Fog.LOBBY_EXIT
    }

    /**
     * The arena overlay: whom you hunt or are hunted by, the hunted's charges and what their stone is doing, the round
     * and its time left, and the bar under it running down. Sent only when a line changes.
     */
    private fun overlays() {
        val secs = when (phase) { Phase.PLAYING -> core.tools.ticksToSeconds(ticks); Phase.COUNTDOWN -> FogRules.ROUND_MINUTES * 60; else -> 0 }
        val passed = if (phase == Phase.PLAYING) ((roundTicks - ticks) * 1000L / roundTicks).toInt().coerceIn(0, 1000) else if (phase == Phase.COUNTDOWN) 0 else 1000
        val time = "Round $round of 2 - time left: ${secs / 60}:${"%02d".format(secs % 60)}"
        val stone = stoneState()
        for (p in players) {
            if (!p.isActive || p.isArtificial) continue
            val isHunted = p === hunted
            val lines = listOf(isHunted.toString(), opponent(p).username, "Charge: ${charges(hunted)}$stone", time, passed.toString(), pickStone(p) ?: "")
            if (shown[p] == lines) continue
            val before = shown[p]
            shown[p] = lines
            if (before?.get(0) != lines[0]) {
                setComponentVisibility(p, Fog.ARENA_OVERLAY, Fog.ARENA_HUNTING, isHunted)
                setComponentVisibility(p, Fog.ARENA_OVERLAY, Fog.ARENA_HUNTED_BY, !isHunted)
            }
            if (before?.get(1) != lines[1]) setInterfaceText(p, lines[1], Fog.ARENA_OVERLAY, Fog.ARENA_NAME)
            if (before?.get(2) != lines[2]) setInterfaceText(p, lines[2], Fog.ARENA_OVERLAY, Fog.ARENA_CHARGE)
            if (before?.get(3) != lines[3]) setInterfaceText(p, lines[3], Fog.ARENA_OVERLAY, Fog.ARENA_TIME)
            if (before?.get(4) != lines[4]) setVarbit(p, Fog.VARBIT_ROUND_PASSED, passed)
            if (before?.get(5) != lines[5]) {
                setComponentVisibility(p, Fog.ARENA_OVERLAY, Fog.ARENA_PICK_STONE, lines[5].isEmpty())
                if (lines[5].isNotEmpty()) setInterfaceText(p, lines[5], Fog.ARENA_OVERLAY, Fog.ARENA_PICK_STONE_TEXT)
            }
        }
    }
    private val shown = HashMap<Player, List<String>>()

    /** What the hunted's stone is doing, after the charge count: gathering (the next packet's size), sheltering, or not held. */
    fun stoneState(): String = when {
        phase != Phase.PLAYING -> ""
        inHouse(hunted) -> " (in house)"
        holdsStone(hunted) -> " (+${FogRules.packet(Fog.distance(hunted.location))})"
        else -> " (no stone)"
    }

    /** The red line over the time for the hunted without a stone in hand, or null. */
    private fun pickStone(p: Player): String? {
        if (p !== hunted || phase != Phase.PLAYING || holdsStone(p)) return null
        return if (Fog.STONES.any { inInventory(p, it) }) "Wield your stone to gather charges!" else "Please pick up a stone!"
    }

    /** Refreshes the overlays now (after the hunted picks up or wields a stone). */
    fun refresh() { shown.clear(); overlays() }

    /**
     * The arena's rules, for every match at once: only a match's two players fight each other, and the hunted may hit
     * back as 2009's did (spells with the game's runes, the spellbook lit for both roles by [Fog.VARBIT_ROLE]; the stone
     * in hand as a fist with no bonuses, and its holder's attack and magic drained); nobody in a house can be attacked
     * or attack; nobody teleports out, nothing is lost on death, and leaving the arena is a forfeit.
     */
    object Arena : MapZone("fist of guthix arena", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.FIRES, ZoneRestriction.TOOLBELT) { // the toolbelt's tools are crafting items too
        override fun configure() {
            register(Fog.ARENA)
            // multi-combat, as the 2009 arena was, so summoning familiars may fight
            core.game.world.map.zone.impl.MultiwayCombatZone.getInstance().register(Fog.ARENA)
        }

        override fun enter(e: Entity): Boolean {
            val p = e as? Player ?: return true
            if (FogMatch.of(p) == null) return true
            p.skullManager.isWilderness = true
            p.skullManager.isSkullCheckDisabled = true
            p.interaction.set(Option._P_ATTACK)
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val p = e as? Player ?: return true
            p.skullManager.isWilderness = false
            p.skullManager.isSkullCheckDisabled = false
            p.interaction.remove(Option._P_ATTACK)
            if (!logout) FogMatch.of(p)?.let { if (it.phase != Phase.OVER) it.forfeit(p) }
            return true
        }

        override fun continueAttack(e: Entity, target: Node, style: CombatStyle?, message: Boolean): Boolean {
            val a = e as? Player ?: return true
            val b = target as? Player ?: return true
            val match = FogMatch.of(a)
            if (match == null || FogMatch.of(b) !== match) { if (message) sendMessage(a, "That isn't your opponent."); return false }
            if (match.phase != Phase.PLAYING) return false
            if (match.inHouse(b)) { if (message) sendMessage(a, "${b.username} is sheltering in a house."); return false }
            if (match.inHouse(a)) { if (message) sendMessage(a, "You can't fight from inside a house."); return false }
            return true
        }

        override fun teleport(e: Entity, type: Int, node: Node?): Boolean {
            if (e is Player && FogMatch.of(e) != null && type != -1) { sendMessage(e, "You can't teleport out of the arena; take a forfeit tunnel to leave."); return false }
            return true
        }

        override fun death(e: Entity, killer: Entity): Boolean {
            val p = e as? Player ?: return false
            val match = FogMatch.of(p) ?: return false
            p.properties.teleportLocation = match.died(p)
            return true
        }

        override fun canLogout(p: Player) = true
    }

    companion object {
        const val ATTR = "fog:match"
        const val LOGOUT = "fog-match"
        val DRAINED = intArrayOf(Skills.ATTACK, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)
        fun of(p: Player): FogMatch? = p.getAttribute(ATTR, null)
    }
}

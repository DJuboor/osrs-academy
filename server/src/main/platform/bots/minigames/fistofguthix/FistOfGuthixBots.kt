package platform.bots.minigames.fistofguthix

import content.minigame.fistofguthix.FistOfGuthix as Fog
import content.minigame.fistofguthix.FogLobby
import content.minigame.fistofguthix.FogListeners
import content.minigame.fistofguthix.FogMatch
import content.minigame.fistofguthix.FogRules
import core.api.setAttribute
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.combat.spell.MagicSpell
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.config.ItemConfigParser
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import platform.bots.minigames.Arm
import platform.bots.minigames.Arms
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Footwork
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Pvp
import platform.bots.minigames.RoleMix
import platform.bots.minigames.pick
import kotlin.random.Random

/** The three ways to hit someone. Every bot can cast: the game hands out runes for any combat spell. */
enum class FogStyle { MELEE, RANGED, MAGIC }

/**
 * A Fist of Guthix bot's lean. Everyone plays both roles, so a lean is how the bot hunts (its main style; it switches
 * when the hunted prays against it) and how it carries the stone: [nerve] is the radius of the ring it circles the Fist
 * on (nearer gathers faster and weakens it more), and a hugger shelters in the houses when the hunter closes in.
 */
enum class FogRole(val style: FogStyle, val nerve: Int, val houses: Boolean) {
    /** melee hunter; as the hunted, circles close by the Fist */
    BRAWLER(FogStyle.MELEE, 3, false),
    /** ranged hunter, a melee weapon in the pack; as the hunted, runs around the middle */
    ARCHER(FogStyle.RANGED, 12, false),
    /** caster with the game's runes, binding runners; as the hunted, hugs the houses */
    MAGE(FogStyle.MAGIC, 8, true),
    /** melee hunter; as the hunted, runs and hugs the houses */
    RUNNER(FogStyle.MELEE, 14, true),
    /** a heavy defender; circles the Fist itself with bandages */
    TANK(FogStyle.MELEE, 2, false),
}

/**
 * Fist of Guthix bots ([PopulationController] "fog", `world.minigame_bots_fog`, 20 by default): scripted players who
 * keep the cave busy all the time, as the 2009 arena was: many pairs at once across the whole cave. [COMMITTED_SHARE] of
 * them are in a game or waiting for the next wave and the rest mill about the lobby; a person waiting is brought a bot
 * near their own combat level (one is logged in for them if none is free).
 *
 * They fight as PvP players did: bandage when low, pray against the opponent's style when their Prayer allows it,
 * spec with [MinigameBot.specials], switch style when the hunted prays against theirs (melee, a bow, or the game's
 * free runes), and fall back to another style when the arrows run out. As the hunted they take a stone from the
 * nearest dispenser and wield it, circle the Fist on their lean's ring ([orbit]) away from the hunter and never on a
 * tile someone else is on, bind and cast at the hunter by their skill ([castBack]), punch when held fast ([cornered]),
 * shelter in the houses and break the orb when it goes badly; as the hunter they run the hunted down wherever it goes
 * and wait on a tile of their own outside a house the hunted hides in. The better ones ([Pvp.Trick]) also put a wall
 * between them and a bow or a spell, bind themselves up inside a house when hurt, and as hunters bind or freeze a runner
 * with the best they have and hit a held one with whatever hurts it most.
 * With `world.minigames_solo` a person waiting alone is brought a bot at once, whether minigame bots are on or not.
 */
object FistOfGuthixBots : PopulationController("fog") {
    override val spawnArea = ZoneBorders(1700, 5597, 1712, 5603)
    val ROLES = RoleMix(listOf(FogRole.BRAWLER to 28, FogRole.ARCHER to 20, FogRole.MAGE to 20, FogRole.RUNNER to 20, FogRole.TANK to 12))
    /** combat-level centres and their weights: pures and mid-levels to maxed mains, as the 2009 game had them */
    val BANDS = listOf(45 to 20, 65 to 25, 85 to 22, 100 to 15, 115 to 10, 128 to 8)
    /** a melee weapon for a ranger's or a mage's pack, by gear tier (iron to dragon scimitar, then a whip) */
    private val BACKUP_MELEE = intArrayOf(1323, 1325, 1329, 1331, 1333, 4587, 4151)
    /** standard spells best first: fire and water wave, blast, bolt, strike (the spellbook's button ids) */
    private val SPELLS = intArrayOf(55, 48, 38, 27, 20, 14, 8, 4)
    private const val BIND = 12
    private const val ANCIENT_STAFF = 4675
    /** the binding spells best first: entangle, snare, bind */
    private val BINDS = intArrayOf(56, 30, BIND)
    /** the share of the population kept in a game or the waiting room; the rest stand about the lobby */
    const val COMMITTED_SHARE = 0.85
    /** how often a pressed hunted of each competence casts (novice to elite): the good ones keep running, since a cast is a
     *  step not taken and the stone charges all the while */
    private val CASTS = doubleArrayOf(0.12, 0.35, 0.5, 0.5)
    /** the share of its hitpoints a house-hugger runs on down to before it shelters */
    private const val SHELTERS_AT = 0.5
    private val PROTECT = mapOf(FogStyle.MELEE to PrayerType.PROTECT_FROM_MELEE, FogStyle.RANGED to PrayerType.PROTECT_FROM_MISSILES, FogStyle.MAGIC to PrayerType.PROTECT_FROM_MAGIC)
    /** when a bot last went through the passage (its teleport lands a tick later) */
    private var lastJoin = -10
    /** the combat level the next profile is built around, when a bot is wanted for someone */
    private var wantLevel: Int? = null

    init {
        // world.minigames_solo: a lone person is brought an opponent now
        FogLobby.lonePlayer = { bringFor(it, solo = true) }
    }

    private fun inCave(p: Player) = Fog.LOBBY.insideBorder(p.location) || Fog.WAITING_ROOM.insideBorder(p.location) || FogMatch.of(p) != null

    override fun peopleAround() = Fog.enabled() && people().any { inCave(it) }

    override fun population() = if (Fog.enabled()) MinigameBots.count(key) else 0

    // ---- who logs in --------------------------------------------------------------------------------------------

    override fun newProfile(): BotProfile {
        val role = ROLES.roll()
        val target = wantLevel ?: Levels.around(pick(BANDS) { it.second }.first, 10).coerceIn(20, 138)
        val levels = levelsNear(target, role)
        val attack = when (role.style) { FogStyle.RANGED -> levels.getValue(Skills.RANGE); FogStyle.MAGIC -> levels.getValue(Skills.MAGIC); else -> levels.getValue(Skills.ATTACK) }
        return BotProfile(role.name, levels, Levels.tierFor(attack, levels.getValue(Skills.DEFENCE)), if (role == FogRole.RUNNER) 0.4 else 0.8, Competence.roll())
    }

    /** A build of [role] whose combat level (summoning counted, as the waiting room counts it) is as near [target] as a few tries get. */
    fun levelsNear(target: Int, role: FogRole): Map<Int, Int> {
        var best: Map<Int, Int> = emptyMap(); var gap = Int.MAX_VALUE
        repeat(80) {
            val c = (target / 1.3 + Random.nextInt(-10, 11)).toInt().coerceIn(3, 99)
            val m = HashMap(Levels.combat(c, 8))
            when (role.style) {
                FogStyle.RANGED -> m[Skills.RANGE] = Levels.around(c + 12, 6)
                FogStyle.MAGIC -> m[Skills.MAGIC] = Levels.around(c + 12, 6)
                else -> {}
            }
            if (role == FogRole.TANK) { m[Skills.DEFENCE] = Levels.around(c + 12, 5); m[Skills.HITPOINTS] = Levels.around(c + 10, 5) }
            m[Skills.PRAYER] = Levels.around((c * (0.5 + Random.nextDouble() * 0.5)).toInt(), 6)
            m[Skills.SUMMONING] = if (c > 50) Levels.around(c - 5, 20) else 1
            val g = Math.abs(combatOf(m) - target)
            if (g < gap) { gap = g; best = m }
            if (g <= 1) return@repeat
        }
        val out = HashMap(best)
        // then a level at a time toward the target, for the ends of the range a random build seldom reaches
        val tune = intArrayOf(Skills.DEFENCE, Skills.HITPOINTS, Skills.PRAYER, Skills.SUMMONING, Skills.ATTACK, Skills.STRENGTH)
        var steps = 0
        while (steps++ < 600) {
            val cb = combatOf(out)
            if (cb == target) break
            val s = if (cb < target) tune.filter { (out[it] ?: 1) < 99 }.minByOrNull { out[it] ?: 1 } ?: break
                    else tune.filter { (out[it] ?: 1) > (if (it == Skills.HITPOINTS) 10 else 1) }.maxByOrNull { out[it] ?: 1 } ?: break
            out[s] = (out[s] ?: 1) + if (cb < target) 1 else -1
        }
        // a spread of skilling levels: Guthix pays the skilled more tokens
        for (s in 0 until Skills.NUM_SKILLS) if (s !in out) out[s] = Levels.around(30, 30)
        return out
    }

    /** The engine's combat level for these levels, plus summoning's eighth (Skills.calculateCombatLevel). */
    fun combatOf(m: Map<Int, Int>): Int {
        fun l(s: Int) = m[s] ?: if (s == Skills.HITPOINTS) 10 else 1
        val base = 0.25 * (l(Skills.DEFENCE) + l(Skills.HITPOINTS) + l(Skills.PRAYER) / 2)
        val melee = 0.325 * (l(Skills.ATTACK) + l(Skills.STRENGTH))
        val range = 0.325 * (l(Skills.RANGE) / 2 * 3)
        val magic = 0.325 * (l(Skills.MAGIC) / 2 * 3)
        return (base + maxOf(melee, range, magic)).toInt() + l(Skills.SUMMONING) / 8
    }

    fun role(bot: MinigameBot) = FogRole.valueOf(bot.profile.role)

    override fun dress(bot: MinigameBot) {
        // no food: the passage turns it away; the game hands out bandages instead
        val role = role(bot)
        Gear.dress(bot.player, bot.profile.gearTier, ranged = role.style == FogStyle.RANGED, mage = role.style == FogStyle.MAGIC, runes = false)
        val p = bot.player
        // the game's runes pay for any combat spell: a mage with an ancient staff and the Magic for it casts ice and blood
        val policy = platform.rl.Seats.rl(bot, key)
        if (!policy && role.style == FogStyle.MAGIC && p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id == ANCIENT_STAFF && p.skills.getStaticLevel(Skills.MAGIC) >= 58 && Pvp.knows(bot, Pvp.Trick.STEP))
            p.spellBookManager.setSpellBook(SpellBook.ANCIENT)
        if (role.style == FogStyle.RANGED || role.style == FogStyle.MAGIC && !policy) bot.player.inventory.add(Item(BACKUP_MELEE[(bot.profile.gearTier - 1).coerceIn(0, BACKUP_MELEE.size - 1)]))
        // most players prayed in this game; a novice often forgets
        bot.memory["prays"] = bot.profile.competence != Competence.NOVICE || Random.nextBoolean()
        setAttribute(bot.player, Fog.MET_FIARA, true)
    }

    // ---- the lobby: a crowd, and an opponent for whoever waits ---------------------------------------------------

    /** In a game, queued in the waiting room, or on the way there. */
    override fun committed(bot: MinigameBot): Boolean {
        val p = bot.player
        return FogMatch.of(p) != null || Fog.WAITING_ROOM.insideBorder(p.location) || bot.memory["joining"] == true
    }

    override fun organise() {
        for (b in bots) {
            val playing = FogMatch.of(b.player) != null
            if (b.memory["playing"] == true && !playing) {
                b.gamesPlayed++; b.memory.remove("joining")
                if (Random.nextInt(4) == 0) b.say(listOf("gg", "gf", "gg wp", "close one").random())
            }
            b.memory["playing"] = playing
        }
        if (!MinigameBots.enabled) return
        // a person waiting is brought a bot near their level
        FogLobby.waiting.firstOrNull { isPerson(it) }?.let { bringFor(it, solo = false) }
        // and the arena stays as full as 2009's: idle bots go through the passage in ones and twos until
        // COMMITTED_SHARE of the population is in a game, waiting for the wave, or on the way
        if (now >= nextDrift) {
            nextDrift = now + Random.nextInt(1, 4)
            val short = wantCommitted() - bots.count { committed(it) }
            if (short > 0) bots.filter { idleInLobby(it) }.shuffled().take(minOf(2, short)).forEach { joinQueue(it) }
        }
    }

    /** How many of the bots should be in a game or queued for one. */
    fun wantCommitted() = (MinigameBots.count(key) * COMMITTED_SHARE).toInt().coerceAtLeast(4)
    private var nextDrift = 0

    private fun level(b: MinigameBot) = FogLobby.level(b.player)

    private fun idleInLobby(b: MinigameBot) = !b.retiring && b.player.isActive && Fog.LOBBY.insideBorder(b.player.location) && FogMatch.of(b.player) == null && b.memory["joining"] != true

    /**
     * A bot within the waiting room's first tolerance of [person]'s combat level through the passage: one already waiting
     * will do; else an idle one near enough; else one logged in for them. With [solo] (world.minigames_solo) the bot
     * comes even when the feature's population is off.
     */
    fun bringFor(person: Player, solo: Boolean) {
        if (now - lastJoin < 3) return
        val lv = FogLobby.level(person)
        val near = { p: Player -> Math.abs(FogLobby.level(p) - lv) <= FogRules.MATCH_LEVELS }
        if (FogLobby.waiting.any { it !== person && it.isArtificial && near(it) }) return
        if (bots.any { it.memory["joining"] == true && near(it.player) }) return
        if (solo && FogLobby.waiting.size > 1) return
        val b = bots.filter { idleInLobby(it) && near(it.player) }.minByOrNull { Math.abs(level(it) - lv) } ?: spawnNear(lv)
        joinQueue(b)
    }

    private fun spawnNear(lv: Int): MinigameBot {
        wantLevel = lv
        try { return spawn() } finally { wantLevel = null }
    }

    /** Through the passage as a person goes; the waiting room's zone queues the bot when the teleport lands. */
    fun joinQueue(b: MinigameBot) {
        lastJoin = now
        b.memory["joining"] = true
        b.memory["joinBy"] = now + 80
    }

    private val ROOM_LINES = listOf("gl", "gl all", "who's hunting first", "hope i get a low lvl", "come on", "need tokens", "lol", "anyone a mage?", "gl hf", "5 more games for gloves")

    // ---- the brain ----------------------------------------------------------------------------------------------

    override fun think(bot: MinigameBot) {
        val m = FogMatch.of(bot.player)
        if (m == null) {
            val p = bot.player
            if (p.properties.teleportLocation != null) return
            if (Fog.WAITING_ROOM.insideBorder(p.location)) {
                // waiting for the wave with everyone else: a step now and then, a word
                bot.memory.remove("joining")
                if (bot.ready() && !bot.busy()) {
                    if (Random.nextInt(40) == 0) bot.say(ROOM_LINES.random()) else if (Random.nextInt(5) == 0) bot.idleAround(p.location, 2)
                    bot.acted(2)
                }
                return
            }
            if (!Fog.LOBBY.insideBorder(p.location)) { p.properties.teleportLocation = Fog.LOBBY_EXIT; return }
            pray(bot, null)
            if (!bot.ready() || bot.busy()) return
            if (bot.memory["joining"] == true) {
                // through the passage by Fiara on foot, as a person goes
                bot.task = "going through the passage"
                if (now > (bot.memory["joinBy"] as? Int ?: 0)) bot.memory.remove("joining")
                else {
                    val passage = RegionManager.getObject(Fog.LOBBY_PASSAGE.x, Fog.LOBBY_PASSAGE.y, Fog.LOBBY_PASSAGE.z, Fog.PASSAGEWAY)
                    if (passage == null || !bot.interact(passage, "go-through")) FogLobby.enterWaitingRoom(p)
                }
                bot.acted(2)
                return
            }
            rearm(bot) // the stone's round left its weapon in the pack
            // back from a game: off the tile everyone comes back to, which a wave's end filled with bots standing in each other
            if (p.location == Fog.LOBBY_EXIT) bot.walkTo(spawnArea.randomWalkableLoc) else bot.idleAround(Location(1706, 5600, 0), 6)
            bot.acted()
            return
        }
        if (m.phase != FogMatch.Phase.PLAYING) return
        // one of the game's RL bots (rl_bots_fog, its share of them) plays every act of its match by the policy through the
        // seat server (platform.rl.Seats.play over the game's space: Fog.Live), where that server serves the space; this
        // brain's turn is its fallback for a tick with no act
        if (platform.rl.Seats.serves(platform.rl.Fog.SPACE) && platform.rl.Seats.rl(bot, key) &&
            platform.rl.Seats.play(bot, key, { platform.rl.Fog.Live(bot.player, m) }) { turn(bot, m) }) return
        turn(bot, m)
    }

    /** One tick of [bot]'s own play in its match [m]. */
    private fun turn(bot: MinigameBot, m: FogMatch) {
        if (!bot.ready()) return
        bot.acted()
        val p = bot.player
        if (p.skills.lifepoints < p.skills.maximumLifepoints * bot.profile.competence.eatAt) bandage(bot)
        // held fast (a bind): a hunter can still swing and cast from where it stands; the hunted can only hit back
        if (p.locks.isMovementLocked) { if (p !== m.hunted) hunter(bot, m) else if (m.holdsStone(p) && !m.inHouse(p)) cornered(bot, m); return }
        if (p === m.hunted) hunted(bot, m) else hunter(bot, m)
    }

    /** A match's end ([FogMatch.finish], both players still in it): each RL bot's result for the game's live check, against
     *  whom (a person, an RL or a scripted bot and its competence), its charges and the other's (Seats.result:
     *  data/logs/rl-seats.jsonl, the live log's end). */
    fun ended(m: FogMatch) {
        val r = m.result ?: return
        for (b in bots.filter { it.player in m.players && platform.rl.Seats.rl(it, key) }) {
            val o = m.opponent(b.player); val them = bots.firstOrNull { it.player === o }
            platform.rl.Seats.result(key, b, platform.rl.Fog.SPACE, linkedMapOf("fog_match" to m.id, "role" to b.profile.role,
                "charges" to m.charges(b.player), "foe_charges" to m.charges(o), "won" to (r.winner === b.player), "tie" to (r.winner == null),
                "forfeit" to (r.forfeit != null), "foe" to o.username, "person" to !o.isArtificial, "foe_rl" to them?.let { platform.rl.Seats.rl(it, key) },
                "foe_competence" to them?.let { platform.rl.Seats.competence(it.profile.competence) }))
        }
    }

    private fun bandage(bot: MinigameBot): Boolean {
        val slot = bot.player.inventory.getSlot(Item(Fog.BANDAGES))
        return slot >= 0 && bot.interact(bot.player.inventory.get(slot), "heal")
    }

    private fun gap(a: Location, b: Location) = maxOf(Math.abs(a.x - b.x), Math.abs(a.y - b.y))

    /** Players other than [me] standing on [loc]. */
    private fun crowd(loc: Location, me: Player) = RegionManager.getLocalPlayers(loc, 0).count { it !== me && !it.isInvisible && it.location == loc }

    /** A walkable tile at or near [loc] that nobody stands on (the nearest free one if every one is taken). */
    fun openTile(loc: Location, me: Player, radius: Int = 3): Location {
        for (r in 0..radius) for (dx in -r..r) for (dy in -r..r) {
            if (maxOf(Math.abs(dx), Math.abs(dy)) != r) continue
            val l = loc.transform(dx, dy, 0)
            if (Fog.houseAt(l) == null && RegionManager.getClippingFlag(l.z, l.x, l.y) == 0 && crowd(l, me) == 0) return l
        }
        return Fog.freeNear(loc, radius)
    }

    /**
     * The radius of the ring this bot circles the Fist on with the stone: its lean's, a little further out the less
     * sure of itself it is, and a tile or two of its own so a lean's bots don't share one circle. 2 to 16: every ring
     * gathers at least 15 charges a packet.
     */
    fun ring(bot: MinigameBot): Int = bot.memory.getOrPut("ring") {
        (role(bot).nerve + (3 - bot.profile.competence.ordinal) + Random.nextInt(0, 3)).coerceIn(2, 16)
    } as Int

    /**
     * A step round the bot's ring: away from [hunter] when one is near (a long stride, turning back only when the
     * hunter has got ahead of it), else a short shuffle the way it was going. Always to a tile nobody is on.
     */
    private fun orbit(bot: MinigameBot, hunter: Location?, shooter: Player? = null) {
        val p = bot.player
        val r = ring(bot)
        // hurt by a bow or a spell: a house or a wall between them, still in the ring's reach of the Fist
        if (shooter != null && p.skills.lifepoints < p.skills.maximumLifepoints * 0.6 && Pvp.knows(bot, Pvp.Trick.SPREAD)) {
            if (!Footwork.sees(shooter.location, p.location) && crowd(p.location, p) == 0 && gap(shooter.location, p.location) > 3) return
            Footwork.cover(p, shooter) { Fog.houseAt(it) == null && Fog.distance(it) <= r + 1 && gap(it, shooter.location) >= gap(p.location, shooter.location) && crowd(it, p) == 0 }?.let { bot.task = "behind cover"; bot.walkTo(it); return }
        }
        val here = Math.atan2((p.location.y - Fog.FIST.y).toDouble(), (p.location.x - Fog.FIST.x).toDouble())
        var dir = bot.memory["dir"] as? Int ?: if (Random.nextBoolean()) 1 else -1
        if (hunter != null) {
            var d = here - Math.atan2((hunter.y - Fog.FIST.y).toDouble(), (hunter.x - Fog.FIST.x).toDouble())
            while (d > Math.PI) d -= 2 * Math.PI
            while (d <= -Math.PI) d += 2 * Math.PI
            if (Math.abs(d) > 0.3 && Math.abs(d) < 2.6) dir = if (d > 0) 1 else -1
        }
        bot.memory["dir"] = dir
        val stride = if (hunter != null) Random.nextInt(5, 9) else Random.nextInt(2, 5)
        val a = here + dir * (stride / r.toDouble()).coerceAtMost(1.3)
        bot.walkTo(openTile(Fog.FIST.transform(Math.round(r * Math.cos(a)).toInt(), Math.round(r * Math.sin(a)).toInt(), 0), p))
    }

    /**
     * A spell at the hunter with the game's runes, as the hunted cast them: the best binding spell its (drained) Magic
     * allows while the hunter is loose, else its best damage spell. A bot with under 20 Magic never casts. True if
     * the spell left its hand.
     */
    private fun castBack(bot: MinigameBot, hunter: Player): Boolean {
        val p = bot.player
        if (p.skills.getStaticLevel(Skills.MAGIC) < 20 || gap(p.location, hunter.location) > 9) return false
        val book = SpellBook.MODERN
        val can = { id: Int -> (book.getSpell(id) as? CombatSpell)?.meetsRequirements(p, false, false) == true }
        val bind = if (!hunter.locks.isMovementLocked && p.getAttribute("entangleDelay", 0) <= now) BINDS.firstOrNull(can) else null
        val spell = bind ?: SPELLS.firstOrNull(can) ?: return false
        platform.bots.minigames.Route.stop(bot)
        if (!MagicSpell.castSpell(p, book, spell, hunter)) return false
        bot.memory["castAt"] = now
        bot.task = "casting at ${hunter.username}"
        return true
    }

    /** Held fast with the stone: a spell at the hunter if it has the Magic, else the stone as a fist once they are beside it. */
    private fun cornered(bot: MinigameBot, m: FogMatch) {
        val p = bot.player
        val hunter = m.hunter
        if (m.inHouse(hunter) || p.properties.spell != null && now - (bot.memory["castAt"] as? Int ?: -9) <= 3) return
        // a novice mostly stands there and takes it
        if (bot.profile.competence == Competence.NOVICE && Random.nextInt(3) != 0) return
        if (castBack(bot, hunter)) return
        if (gap(p.location, hunter.location) <= 1 && !p.properties.combatPulse.isAttacking && bot.canAttack(hunter)) { bot.attack(hunter); bot.task = "punching back" }
    }

    /** Whether [bot], the hunted with its hunter on it, makes for a house: a hugger or an elite, once hurt ([SHELTERS_AT]). */
    fun shelters(bot: MinigameBot) = (role(bot).houses || bot.profile.competence == Competence.ELITE) && bot.hp < bot.maxHp * SHELTERS_AT

    private fun hunted(bot: MinigameBot, m: FogMatch) {
        val p = bot.player
        val hunter = m.hunter
        val skill = bot.profile.competence
        // its fighting back is decided here, a spell or a punch at a time: left to retaliate it would stand and trade blows
        p.properties.isRetaliating = false
        // in a house: wait the hunter out a while, then leave by the barrier away from them (the sharper ones now and
        // then by the portal, to come out of another house)
        if (m.inHouse(p)) {
            pray(bot, null)
            // hurt, it binds itself up while it waits in here, where no hunter reaches; not longer: nothing charges inside
            if (now < (bot.memory["houseUntil"] as? Int ?: 0)) {
                if (p.skills.lifepoints < p.skills.maximumLifepoints * 0.6 && Pvp.knows(bot, Pvp.Trick.HEAL) && bandage(bot)) bot.task = "bandaging inside"
                return
            }
            val house = Fog.houseAt(p.location)!!
            val portal = if (skill.ordinal >= Competence.SKILLED.ordinal && Random.nextInt(3) == 0) RegionManager.getObject(house.x, house.y, house.z, Fog.HOUSE_PORTAL) else null
            if (portal != null && bot.interact(portal, "use")) { bot.memory["houseUntil"] = now + Random.nextInt(3, 9); return }
            barrier(house, Location(house.x * 2 - hunter.location.x, house.y * 2 - hunter.location.y, 0))?.let { bot.interact(it, "pass") }
            return
        }
        // pray against the hunter while they are near (prayer drains, so off when they are not)
        val threat = !m.inHouse(hunter) && bot.near(hunter.location, 12)
        pray(bot, if (threat) styleOf(hunter) else null)
        if (!m.holdsStone(p)) {
            bot.task = "fetching a stone"
            if (p.inventory.containsItem(Item(Fog.STONE))) { wieldStone(bot); m.refresh(); return }
            val d = Fog.DISPENSERS.flatMap { listOf(it.first, it.second) }.minByOrNull { it.getDistance(p.location) }!!
            if (bot.near(d, 1)) RegionManager.getObject(d.x, d.y, d.z, Fog.STONE_DISPENSER)?.let { bot.interact(it, "take-stone") } else bot.walkTo(d)
            return
        }
        // a spell on its way out of the hand is let go before the next step
        if (p.properties.spell != null && now - (bot.memory["castAt"] as? Int ?: -9) <= 3) return
        // "dd": standing on another hunted's tile for a few seconds, so the hunter's click finds the wrong one
        if (now < (bot.memory["ddUntil"] as? Int ?: 0)) return
        if (p.properties.combatPulse.isAttacking) p.properties.combatPulse.stop() // no chasing the hunter with the stone
        p.properties.spell = null
        if (bot.fumble()) return
        val away = gap(p.location, hunter.location)
        // pressed: the hunter is within a few steps of being able to hit (a bow or a spell reaches eight tiles)
        val pressed = away <= (if (styleOf(hunter) == FogStyle.MELEE) 1 else 8) + 3
        val close = away <= 3
        // badly hurt with the hunter on them and the Fist a run away: the orb, once (a novice breaks it wherever it stands)
        if (close && p.skills.lifepoints < p.skills.maximumLifepoints * 0.35 && (Fog.distance(p.location) > 5 || skill == Competence.NOVICE)) {
            val orb = p.inventory.getSlot(Item(Fog.TELE_ORB))
            if (orb >= 0) { bot.interact(p.inventory.get(orb), "teleport"); return }
        }
        // a hugger (and any elite bot) shelters in the nearest house once hurt with the hunter on it; until then it runs, as
        // the rest do even when hurt, since nothing charges inside
        if (close && shelters(bot) && m.canEnterHouse(p) == null) {
            bot.task = "sheltering"
            val house = Fog.HOUSES.minByOrNull { it.getDistance(p.location) }!!
            val side = FogListeners.barrierNear(house, p.location)
            val outside = house.transform(Integer.signum(side.x - house.x) * 3, Integer.signum(side.y - house.y) * 3, 0)
            if (bot.near(outside, 1)) {
                barrier(house, p.location)?.let { if (bot.interact(it, "pass")) bot.memory["houseUntil"] = now + Random.nextInt(8, 25) }
            } else bot.walkTo(outside)
            return
        }
        if (pressed) {
            // fights back by skill: a bind to get away, then damage between steps
            if (Random.nextDouble() < CASTS[skill.ordinal] && castBack(bot, hunter)) return
            // rarely, and only for a few seconds: onto another hunted's tile (never more than three on one)
            if (skill != Competence.NOVICE && now > (bot.memory["ddNext"] as? Int ?: 0) && Random.nextInt(30) == 0) {
                bot.memory["ddNext"] = now + 150
                val other = bots.map { it.player }.firstOrNull { o -> o !== p && !o.isInvisible && gap(o.location, p.location) in 1..6 && FogMatch.of(o)?.let { it.hunted === o && it.holdsStone(o) } == true && crowd(o.location, p) <= 1 }
                if (other != null) { bot.task = "dd"; bot.walkTo(other.location); bot.say("dd"); bot.memory["ddUntil"] = now + Random.nextInt(6, 14); return }
            }
            // and keeps moving, every decision, round the Fist away from the hunter
            bot.task = "running"
            orbit(bot, hunter.location, hunter.takeIf { styleOf(it) != FogStyle.MELEE })
            return
        }
        // nobody on it: gather on its ring, shifting now and then and never sharing a tile
        bot.task = "gathering"
        if (Math.abs(Fog.distance(p.location) - ring(bot)) > 2 || crowd(p.location, p) > 0 || Random.nextInt(6) == 0) orbit(bot, null)
    }

    /** Wields the stone, its weapon and shield into the pack (the stone takes both hands). */
    private fun wieldStone(bot: MinigameBot) {
        val p = bot.player
        if (bot.wield(Fog.STONE) && holding(p)) return
        for (slot in intArrayOf(EquipmentContainer.SLOT_WEAPON, EquipmentContainer.SLOT_SHIELD)) {
            val held = p.equipment.get(slot) ?: continue
            if (p.inventory.add(held)) p.equipment.replace(null, slot)
        }
        val stone = p.inventory.getSlot(Item(Fog.STONE))
        if (stone >= 0 && p.equipment.get(EquipmentContainer.SLOT_WEAPON) == null && p.inventory.remove(p.inventory.get(stone))) p.equipment.replace(Item(Fog.STONE), EquipmentContainer.SLOT_WEAPON)
    }

    private fun holding(p: Player) = FogMatch.of(p)?.holdsStone(p) == true

    private fun hunter(bot: MinigameBot, m: FogMatch) {
        val p = bot.player
        p.properties.isRetaliating = true
        rearm(bot)
        val target = m.hunted
        if (m.inHouse(target)) {
            // wait for them to come out, between their house and the Fist, on a tile of its own
            bot.task = "waiting outside the house"
            pray(bot, null)
            p.properties.combatPulse.stop()
            val house = Fog.houseAt(target.location)!!
            val wait = house.transform(Integer.signum(Fog.FIST.x - house.x) * 5, Integer.signum(Fog.FIST.y - house.y) * 5, 0)
            if (!bot.near(wait, 3) || crowd(p.location, p) > 0) bot.walkTo(openTile(wait.transform(Random.nextInt(-2, 3), Random.nextInt(-2, 3), 0), p))
            return
        }
        // the hunted may be casting or punching back: pray against that while it lasts
        pray(bot, if (target.properties.combatPulse.isAttacking && target.properties.combatPulse.getVictim() === p) styleOf(target) else null)
        if (bot.fumble()) return
        // out of sight across the cave: run at where they are now, every decision, until they are close enough to fight
        if (gap(p.location, target.location) > 12 && !p.locks.isMovementLocked) {
            bot.task = "chasing ${target.username}"
            if (p.properties.combatPulse.isAttacking) p.properties.combatPulse.stop()
            bot.walkTo(target.location)
            return
        }
        fight(bot, target, chooseStyle(bot, target))
    }

    // ---- fighting like a player ---------------------------------------------------------------------------------

    /** The styles the bot can fight with now: melee with a melee weapon worn or carried, ranged with a bow and arrows, magic for a mage. */
    fun styles(bot: MinigameBot): List<FogStyle> {
        val p = bot.player
        val out = ArrayList<FogStyle>()
        if (meleeWeapon(bot) != null) out.add(FogStyle.MELEE)
        if (bow(bot) != null && (p.equipment.get(EquipmentContainer.SLOT_ARROWS)?.amount ?: 0) > 0) out.add(FogStyle.RANGED)
        // the game's runes are in every pack, but only a mage (in robes, staff in hand) fights with them: a bot in plate
        // that turned to spells hit nothing and looked like no player ever did
        if (role(bot).style == FogStyle.MAGIC || out.isEmpty()) out.add(FogStyle.MAGIC)
        return out
    }

    /**
     * The style to hit [target] with: the lean's own while it works; another when the arrows run out; and, for any but
     * a novice, another when the hunted prays against it (a sharper bot notices sooner).
     */
    fun chooseStyle(bot: MinigameBot, target: Player): FogStyle {
        val have = styles(bot)
        var s = bot.memory["style"] as? FogStyle ?: role(bot).style
        if (s !in have) s = if (role(bot).style in have) role(bot).style else have.first()
        val blocked = protecting(target)
        // held where it stands, with no way to hit back worth the name: whatever hurts it most, a blade beside it often
        if (Pvp.held(target) >= 3 && have.size > 1 && Pvp.knows(bot, Pvp.Trick.STEP)) {
            val main = bot.player.getAttribute(Gear.MAIN, 0)
            s = have.maxByOrNull { Arms.worth(bot, Arm(Pvp.Style.valueOf(it.name), if (it == FogStyle.MELEE) meleeWeapon(bot) ?: main else main, hashMapOf()), target) }!!
            if (s != bot.memory["style"]) { bot.memory["style"] = s; bot.player.properties.combatPulse.stop() }
            return s
        }
        val notices = when (bot.profile.competence) { Competence.NOVICE -> 0; Competence.AVERAGE -> 3; Competence.SKILLED -> 2; Competence.ELITE -> 1 }
        if (s == blocked && notices > 0 && Random.nextInt(notices) == 0) s = have.filter { it != blocked }.randomOrNull() ?: s
        if (s != bot.memory["style"]) { bot.memory["style"] = s; bot.player.properties.combatPulse.stop() }
        return s
    }

    private fun fight(bot: MinigameBot, target: Player, style: FogStyle) {
        val p = bot.player
        bot.task = "hunting ${target.username} (${style.name.lowercase()})"
        when (style) {
            FogStyle.MAGIC -> {
                bot.player.getAttribute(Gear.MAIN, 0).takeIf { isStaff(it) }?.let { wieldWeapon(bot, it) } // back from a blade
                if (p.spellBookManager.spellBook == SpellBook.ANCIENT.interfaceId) { Pvp.engage(bot, target); return } // ice, then blood while it holds
                val book = SpellBook.MODERN
                // a runner gets bound now and then, as 2009's hunters did, and whenever it is loose by those who know their freezes, with the best they have
                val can = { id: Int -> (book.getSpell(id) as? CombatSpell)?.meetsRequirements(p, false, false) == true }
                val running = target.walkingQueue.isMoving && !bot.near(target.location, 2)
                val knows = Pvp.knows(bot, Pvp.Trick.STEP)
                val hold = if (Pvp.held(target) > 0) null else if (knows) BINDS.firstOrNull(can) else BIND.takeIf(can)
                val bind = hold != null && running && (bot.memory["boundAt"] as? Int ?: -99) < now - (if (knows) 10 else 20)
                val spell = if (bind) hold else SPELLS.firstOrNull { (book.getSpell(it) as? CombatSpell)?.meetsRequirements(p, false, false) == true }
                if (spell != null) {
                    if (bind) bot.memory["boundAt"] = now
                    platform.bots.minigames.Route.stop(bot)
                    MagicSpell.castSpell(p, book, spell, target) // false while the last cast's delay runs: the next decision tries again
                    return
                }
            }
            FogStyle.RANGED -> bow(bot)?.let { wieldWeapon(bot, it) }
            FogStyle.MELEE -> meleeWeapon(bot)?.let { wieldWeapon(bot, it) }
        }
        // and a hunter left standing out of reach of a hunted who ran clicks them again
        val stranded = !p.walkingQueue.isMoving && gap(p.location, target.location) > (if (style == FogStyle.MELEE) 1 else 7)
        if (p.properties.combatPulse.getVictim() !== target || !p.properties.combatPulse.isAttacking || stranded) bot.attack(target)
    }

    /** The bot's bow, worn or carried: its main weapon when that is a bow. */
    private fun bow(bot: MinigameBot): Int? = bot.player.getAttribute(Gear.MAIN, 0).takeIf { it != 0 && isBow(it) && has(bot, it) }

    /** A melee weapon worn or carried: the main one, else the pack's backup (not the spec weapon). */
    private fun meleeWeapon(bot: MinigameBot): Int? {
        val main = bot.player.getAttribute(Gear.MAIN, 0)
        if (main != 0 && !isBow(main) && !isStaff(main) && has(bot, main)) return main
        return BACKUP_MELEE.firstOrNull { has(bot, it) }
    }

    private fun has(bot: MinigameBot, id: Int) = bot.player.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id == id || bot.player.inventory.containsItem(Item(id))
    private fun isBow(id: Int) = Item(id).name.lowercase().let { it.contains("bow") }
    private fun isStaff(id: Int) = Item(id).name.lowercase().let { it.contains("staff") }

    /** Puts [id] in hand from the pack, as a player clicks Wield; a shield it can't be worn with goes into the pack. */
    private fun wieldWeapon(bot: MinigameBot, id: Int) {
        val p = bot.player
        if (p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id == id) return
        if (bot.wield(id) && p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id == id) return
        val slot = p.inventory.getSlot(Item(id))
        if (slot < 0) return
        val item = p.inventory.get(slot)
        if (!p.inventory.remove(item, slot, true)) return
        p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.let { p.inventory.add(it) }
        if (Gear.twoHanded(id)) p.equipment.get(EquipmentContainer.SLOT_SHIELD)?.let { if (p.inventory.add(it)) p.equipment.replace(null, EquipmentContainer.SLOT_SHIELD) }
        p.equipment.replace(Item(id), EquipmentContainer.SLOT_WEAPON)
        p.properties.combatPulse.updateStyle()
    }

    /** Back in its own kit after a round as the hunted: the armour pieces the stone displaced and the main weapon in hand. */
    private fun rearm(bot: MinigameBot) {
        val p = bot.player
        val weapon = p.equipment.get(EquipmentContainer.SLOT_WEAPON)
        if (weapon != null && weapon.id !in Fog.STONES) return
        val main = p.getAttribute(Gear.MAIN, 0)
        if (main != 0 && p.inventory.containsItem(Item(main))) wieldWeapon(bot, main)
        else BACKUP_MELEE.firstOrNull { p.inventory.containsItem(Item(it)) }?.let { wieldWeapon(bot, it) }
        val twoHanded = p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.let { Gear.twoHanded(it.id) } == true
        for (item in p.inventory.toArray()) {
            if (item == null || item.id in Fog.GAME_ITEMS) continue
            val slot = item.definition.getConfiguration<Int>(ItemConfigParser.EQUIP_SLOT, -1)
            if (slot < 0 || slot == EquipmentContainer.SLOT_WEAPON || slot == EquipmentContainer.SLOT_SHIELD && twoHanded) continue
            if (p.equipment.get(slot) == null && p.inventory.remove(item)) p.equipment.replace(item, slot)
        }
    }

    /** The style [o] is fighting with, or would: their swing if they're attacking, else what they hold. */
    fun styleOf(o: Player): FogStyle {
        val pulse = o.properties.combatPulse
        if (pulse.isAttacking) return when (pulse.style) { CombatStyle.RANGE -> FogStyle.RANGED; CombatStyle.MAGIC -> FogStyle.MAGIC; else -> FogStyle.MELEE }
        if (o.properties.autocastSpell != null) return FogStyle.MAGIC
        val held = o.equipment.get(EquipmentContainer.SLOT_WEAPON)?.name?.lowercase() ?: return FogStyle.MELEE
        return when { held.contains("bow") || held.contains("dart") || held.contains("knife") -> FogStyle.RANGED; held.contains("staff") || held.contains("wand") -> FogStyle.MAGIC; else -> FogStyle.MELEE }
    }

    /** The style [o] is praying against, if any. */
    fun protecting(o: Player): FogStyle? = PROTECT.entries.firstOrNull { o.prayer.get(it.value) }?.key

    /** Protects against [style] if the bot prays and its Prayer allows it (the game permits prayers), else turns protection off. */
    fun pray(bot: MinigameBot, style: FogStyle?) {
        val p = bot.player
        val want = if (bot.memory["prays"] == true && p.skills.prayerPoints > 0) style?.let { PROTECT[it] } else null
        for (t in PROTECT.values) if (t != want && p.prayer.get(t)) p.prayer.toggle(t)
        if (want != null && !p.prayer.get(want)) p.prayer.toggle(want)
    }

    private fun barrier(house: Location, toward: Location): Scenery? {
        val loc = FogListeners.barrierNear(house, toward)
        return RegionManager.getObject(loc.x, loc.y, loc.z, Fog.ENERGY_BARRIER)
    }
}

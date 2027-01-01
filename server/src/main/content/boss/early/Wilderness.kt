package content.boss.early

import content.boss.early.EarlyBosses.anim
import content.boss.early.EarlyBosses.beside
import content.boss.early.EarlyBosses.distance
import content.boss.early.EarlyBosses.land
import content.boss.early.EarlyBosses.oneIn
import content.boss.early.EarlyBosses.protects
import content.boss.early.EarlyBosses.roll
import content.data.BossKillCounter
import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction

/** What is thrown [at] tiles and goes off there: the archaeologist's books and the Fanatic's orbs. */
private fun blast(npc: NPC, tile: Location, spot: Int, height: Int, direct: Int, splash: Int, delay: Int = 0) {
    Graphics.send(Graphics(spot, height, delay), tile)
    playGlobalAudio(tile, 360, delay, 1, 5)
    for (p in RegionManager.getLocalPlayers(tile, 1)) {
        val max = if (p.location == tile) direct else splash
        if (max > 0) land(npc, p, null, RandomFunction.random(max + 1), 1, max)
    }
}

private fun fly(from: Location, to: Location, spot: Int, up: Int, down: Int, start: Int, end: Int) =
    Projectile.create(from, to, spot, up, down, start, end, 40, 11).send()

/**
 * Bellock, the Crazy archaeologist of the ruins south of the graveyard, as OSRS's: a book at whoever he fights, or as often
 * a punch beside them (up to [MAX] either way), and at most once in [RAINS_APART] ticks his rain of knowledge: three books,
 * one where they stand, each bursting over the tiles round it, and two more from where the first fell.
 */
object Archaeologist {
    const val MAX = 14
    const val RAIN = 24
    const val RAIN_SPLASH = 8
    const val RANGE = 7
    const val RAINS_APART = 25
    private const val RAINED = "academy:archaeologist:rained"
    private val QUOTES = listOf("You belong in a museum!", "I'm Bellock - respect me!", "Get off my site!", "These ruins are mine!", "Taste my knowledge!",
        "No-one messes with Bellock's dig!")

    object Swing : BossSwing() {
        override fun reaches(npc: NPC, p: Entity): Boolean = distance(npc, p) in 1..RANGE && isProjectileClipped(npc, p, false)
        override fun attack(npc: NPC, p: Player) {
            val near = beside(npc, p)
            val ready = GameWorld.ticks - getAttribute(npc, RAINED, -RAINS_APART) >= RAINS_APART
            when {
                ready && oneIn(3) -> rain(npc, p)
                near && oneIn(2) -> punch(npc, p)
                else -> book(npc, p)
            }
        }
    }

    private fun punch(npc: NPC, p: Player) {
        npc.animate(anim(422))
        sendChat(npc, QUOTES.random(RandomFunction.RANDOM.asKotlinRandom()))
        val hit = roll(npc, p, CombatStyle.MELEE, MAX)
        p.animate(p.properties.defenceAnimation)
        land(npc, p, CombatStyle.MELEE, hit, 1, MAX)
    }

    private fun book(npc: NPC, p: Player) {
        npc.animate(anim(3353))
        sendChat(npc, QUOTES.random(RandomFunction.RANDOM.asKotlinRandom()))
        val lands = 46 + 5 * distance(npc, p).coerceAtLeast(1)
        playGlobalAudio(npc.location, 2708, 0, 1, 8)
        Projectile.create(npc, p, 3723, 40, 36, 41, lands, 15, 11).send()
        p.graphics(Graphics(305, 0, lands))
        playAudio(p, 360, lands)
        land(npc, p, CombatStyle.RANGE, roll(npc, p, CombatStyle.RANGE, MAX), (lands + 29) / 30, MAX)
    }

    /** [n] tiles round [centre] but those in [not]: within two of it, now and then four. */
    fun round(centre: Location, n: Int, not: Collection<Location>): List<Location> {
        val r = if (oneIn(10)) 4 else 2
        return (-r..r).flatMap { x -> (-r..r).map { y -> centre.transform(x, y, 0) } }.filter { it != centre && it !in not }.shuffled(RandomFunction.RANDOM).take(n)
    }

    fun rain(npc: NPC, p: Player) {
        setAttribute(npc, RAINED, GameWorld.ticks)
        npc.animate(anim(3353))
        sendChat(npc, "Rain of knowledge!")
        val centre = p.location
        val first = listOf(centre) + round(centre, 2, emptyList())
        playGlobalAudio(npc.location, 2708, 0, 3, 10)
        first.forEachIndexed { i, t -> fly(npc.location, t, 3724, 40, 2, 41 + 2 * i, 120 + 2 * i) }
        runWorldTask(4) {
            if (!npc.isActive || npc.skills.lifepoints <= 0) return@runWorldTask
            for (t in first) blast(npc, t, 157, 75, RAIN, RAIN_SPLASH, 2)
            val second = round(centre, 2, first)
            playGlobalAudio(centre, 2708, 0, 3, 10)
            second.forEachIndexed { i, t -> fly(centre, t, 3724, 2, 2, 0, 120 + 2 * i) }
            runWorldTask(4) { if (npc.isActive) for (t in second) blast(npc, t, 157, 75, RAIN, RAIN_SPLASH, 2) }
        }
    }
}

/**
 * The Chaos Fanatic west of the Lava Maze, as OSRS's: red orbs (magic, up to [MAX]); now and then three green ones that burst
 * where they fall, one of them where his target stood (up to [BURST]), after which his next [RED_AFTER] are red; and rarely one
 * that takes what his target wields, or wears, off them into a pack with room for it.
 */
object Fanatic {
    const val MAX = 21
    const val BURST = 31
    const val RANGE = 9
    const val RED_AFTER = 12
    private const val RED = "academy:fanatic:red"
    private val QUOTES = listOf("BURN!", "WEUGH!", "Devilish Oxen Roll!", "All your wilderness are belong to them!", "AhehHeheuhHhahueHuUEehEahAh",
        "I shall call him squidgy and he shall be my squidgy!")

    object Swing : BossSwing() {
        override fun reaches(npc: NPC, p: Entity): Boolean = distance(npc, p) in 1..RANGE && isProjectileClipped(npc, p, false)
        override fun attack(npc: NPC, p: Player) {
            npc.animate(anim(811))
            val red = getAttribute(npc, RED, 0)
            if (red > 0) { setAttribute(npc, RED, red - 1); orb(npc, p); return }
            when (RandomFunction.random(15)) {
                in 0..9 -> orb(npc, p)
                in 10..13 -> { setAttribute(npc, RED, RED_AFTER); burst(npc, p) }
                else -> disarming(npc, p)
            }
        }
    }

    private fun orb(npc: NPC, p: Player) {
        sendChat(npc, QUOTES.random(RandomFunction.RANDOM.asKotlinRandom()))
        val lands = 46 + 5 * distance(npc, p).coerceAtLeast(1)
        playGlobalAudio(npc.location, 2708, 0, 1, 8)
        Projectile.create(npc, p, 554, 41, 36, 41, lands, 15, 11).send()
        p.graphics(Graphics(305, 0, lands))
        playAudio(p, 360, lands)
        land(npc, p, CombatStyle.MAGIC, roll(npc, p, CombatStyle.MAGIC, MAX), (lands + 29) / 30, MAX)
    }

    fun burst(npc: NPC, p: Player) {
        playGlobalAudio(npc.location, 2708, 0, 3, 10)
        val tiles = listOf(p.location) + List(2) { p.location.transform(RandomFunction.random(-3, 4), RandomFunction.random(-3, 4), 0) }
        tiles.forEachIndexed { i, t -> fly(npc.location, t, 551, 41, 2, 41 + 2 * i, 150 + 2 * i) }
        runWorldTask(5) { tiles.forEachIndexed { i, t -> blast(npc, t, if (i == 0) 552 else 157, 75, BURST, 0, 2 * i) } }
    }

    private fun disarming(npc: NPC, p: Player) {
        sendChat(npc, QUOTES.random(RandomFunction.RANDOM.asKotlinRandom()))
        Projectile.create(npc, p, 551, 31, 43, 40, 80, 16).send()
        runWorldTask(3) { if (p.isActive && p.skills.lifepoints > 0) disarm(p) }
    }

    /** Off comes what [p] wields, or anything else worn when that is nothing: only with room for it. */
    fun disarm(p: Player): Boolean {
        if (freeSlots(p) == 0) return false
        val item = p.equipment[EquipmentContainer.SLOT_WEAPON] ?: p.equipment.toArray().filterNotNull().randomOrNull(RandomFunction.RANDOM.asKotlinRandom()) ?: return false
        if (!p.inventory.hasSpaceFor(item) || !p.equipment.remove(item)) return false
        p.inventory.add(item)
        p.properties.combatPulse.stop()
        sendMessage(p, "You have been disarmed!")
        return true
    }
}

/**
 * Scorpia, in the cave under the Scorpion Pit, as OSRS's: blows up to [MAX], each draining [DRAINS] prayer points through
 * Protect from Melee, one in four of them poisoning; the first hit on her at half her hitpoints or less calls two
 * guardians, who heal her while they can reach her. Her offspring spit from all round the cave.
 */
object Scorpia {
    const val MAX = 16
    const val DRAINS = 2.0
    const val POISON = 20
    const val OFFSPRING_MAX = 2
    const val OFFSPRING_POISON = 6
    const val OFFSPRING_RANGE = 7
    const val HEALS = 8
    const val HEALS_EVERY = 3
    const val HEALS_WITHIN = 3
    const val LEAVES_AFTER = 25
    const val CALLED = "academy:scorpia:called"
    const val QUEEN = "academy:scorpia:queen"
    const val HEALED = "academy:scorpia:healed"
    private const val GUARDS = "academy:scorpia:guards"

    object Swing : BossSwing() {
        override fun reaches(npc: NPC, p: Entity): Boolean = beside(npc, p)
        override fun attack(npc: NPC, p: Player) {
            npc.animate(anim(6254))
            playGlobalAudio(npc.centerLocation, 3611)
            if (protects(p, CombatStyle.MELEE)) p.skills.decrementPrayerPoints(DRAINS)
            p.animate(p.properties.defenceAnimation)
            land(npc, p, CombatStyle.MELEE, roll(npc, p, CombatStyle.MELEE, MAX), 1, MAX)
            if (oneIn(4)) runWorldTask(1) { if (p.isActive) applyPoison(p, npc, POISON * 5) }
        }
    }

    object Spit : BossSwing() {
        override fun reaches(npc: NPC, p: Entity): Boolean = distance(npc, p) in 1..OFFSPRING_RANGE && isProjectileClipped(npc, p, false)
        override fun attack(npc: NPC, p: Player) {
            npc.animate(anim(6261))
            playAudio(p, 3611)
            p.animate(p.properties.defenceAnimation)
            land(npc, p, CombatStyle.RANGE, roll(npc, p, CombatStyle.RANGE, OFFSPRING_MAX), 1, OFFSPRING_MAX)
            if (oneIn(4)) runWorldTask(1) { if (p.isActive) applyPoison(p, npc, OFFSPRING_POISON * 5) }
        }
    }

    fun guards(queen: NPC): List<NPC> = getAttribute<List<NPC>>(queen, GUARDS, emptyList()).filter { it.isActive && it.skills.lifepoints > 0 }

    /** Two guardians beside her, once a life. */
    fun call(queen: NPC) {
        if (getAttribute(queen, CALLED, false)) return
        setAttribute(queen, CALLED, true)
        val s = queen.size()
        val beside = (-1..s).flatMap { x -> (-1..s).map { y -> queen.location.transform(x, y, 0) } }.filter { EarlyBosses.gap(queen, it).let { (x, y) -> x + y == 1 } && EarlyBosses.free(it) }
        setAttribute(queen, GUARDS, beside.shuffled(RandomFunction.RANDOM).take(2).map { at ->
            NPC.create(EarlyBosses.SCORPIA_GUARDIAN, at).also {
                it.isRespawn = false
                it.properties.isRetaliating = false
                setAttribute(it, QUEEN, queen)
                setAttribute(it, HEALED, GameWorld.ticks)
                it.init()
            }
        })
    }

    /** The pit's cave mouths and, each below its own, the ways back up. */
    val WAYS = listOf(
        Location.create(3231, 3936, 0) to Location.create(3233, 10331, 0),
        Location.create(3231, 3951, 0) to Location.create(3232, 10352, 0),
        Location.create(3241, 3949, 0) to Location.create(3243, 10352, 0))

    /** Through, on hands and knees, to a tile beside the other end. */
    fun crawl(p: Player, to: Location) {
        lock(p, 3)
        animate(p, 2796)
        runWorldTask(2) {
            if (!p.isActive) return@runWorldTask
            teleport(p, to)
            p.animate(core.game.node.entity.impl.Animator.RESET_A)
        }
    }

    /** Where one comes out beside the object at [way]: the nearest tile that can be stood on, on the way in's side. */
    fun landing(way: Location, towards: Int): Location =
        (0..6).flatMap { r -> (-r..r + 3).flatMap { x -> (-r..r + 1).map { y -> way.transform(x, y, 0) } } }.distinct()
            .filter { EarlyBosses.free(it) }.minByOrNull { it.getDistance(way.transform(1, towards, 0)) } ?: way
}

/** Java's random as Kotlin's, for picks. */
private fun java.util.Random.asKotlinRandom(): kotlin.random.Random = object : kotlin.random.Random() {
    override fun nextBits(bitCount: Int): Int = this@asKotlinRandom.nextInt() ushr (32 - bitCount) and (if (bitCount == 0) 0 else -1)
}

/** What the three of the Wilderness share: kills counted, a cry, rewards that come in twos. */
abstract class WildBoss(id: Int, private val swing: BossSwing, private val xp: Double, private val pairs: Map<Int, Item> = emptyMap(), private val cry: String? = null) : NPCBehavior(id) {
    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = swing
    override fun getXpMultiplier(self: NPC, attacker: Entity): Double = xp
    override fun canSelectTarget(self: NPC, target: Entity): Boolean = target is Player
    override fun onDeathStarted(self: NPC, killer: Entity) { if (cry != null) sendChat(self, cry) }
    override fun onDeathFinished(self: NPC, killer: Entity) { BossKillCounter.addToBossKillCount(killer as? Player, self.id) }
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        EarlyPets.claim(killer as? Player, drops)
        for (d in drops.toList()) pairs[d.id]?.let { drops.add(Item(it.id, it.amount)) }
    }
}

/** Six noted uncut emeralds come with four noted uncut sapphires. */
private val GEMS = mapOf(1622 to Item(1624, 4))

class ArchaeologistBehavior : WildBoss(EarlyBosses.ARCHAEOLOGIST, Archaeologist.Swing, 1.25, GEMS, "Ow!")

class FanaticBehavior : WildBoss(EarlyBosses.FANATIC, Fanatic.Swing, 1.125, GEMS + (1033 to Item(1035)))

class ScorpiaBehavior : WildBoss(EarlyBosses.SCORPIA, Scorpia.Swing, 1.3) {
    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (self.skills.lifepoints <= self.skills.maximumLifepoints / 2) Scorpia.call(self)
    }

    override fun tick(self: NPC): Boolean {
        if (self.skills.lifepoints >= self.skills.maximumLifepoints && getAttribute(self, Scorpia.CALLED, false) && Scorpia.guards(self).isEmpty() && !self.properties.combatPulse.isAttacking)
            removeAttribute(self, Scorpia.CALLED)
        return true
    }

    override fun onRespawn(self: NPC) { removeAttribute(self, Scorpia.CALLED) }
}

class OffspringBehavior : NPCBehavior(EarlyBosses.SCORPIA_OFFSPRING) {
    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = Scorpia.Spit
    override fun canSelectTarget(self: NPC, target: Entity): Boolean = target is Player
}

class GuardianBehavior : NPCBehavior(EarlyBosses.SCORPIA_GUARDIAN) {
    override fun canSelectTarget(self: NPC, target: Entity): Boolean = false

    /** Follows its queen and heals her from close by; gone once she is, or when it has healed nothing for too long. */
    override fun tick(self: NPC): Boolean {
        if (self.skills.lifepoints <= 0) return true
        val queen = getAttribute<NPC?>(self, Scorpia.QUEEN, null)
        val since = GameWorld.ticks - getAttribute(self, Scorpia.HEALED, GameWorld.ticks)
        if (queen == null || !queen.isActive || queen.isInvisible || queen.skills.lifepoints <= 0 || since >= Scorpia.LEAVES_AFTER) { self.clear(); return false }
        val away = distance(queen, self)
        if (away in 1..Scorpia.HEALS_WITHIN && since >= Scorpia.HEALS_EVERY && queen.skills.lifepoints < queen.skills.maximumLifepoints) {
            setAttribute(self, Scorpia.HEALED, GameWorld.ticks)
            self.face(queen)
            Projectile.create(self, queen, 109, 43, 25, 57, 75, 15).send()
            queen.skills.heal(Scorpia.HEALS)
        }
        if (away > 1) Pathfinder.find(self, queen, true, Pathfinder.DUMB).walk(self) else if (away == 0) Pathfinder.find(self, queen.location.transform(-1, 0, 0), true, Pathfinder.DUMB).walk(self)
        return false
    }
}

class ScorpiaListener : InteractionListener {
    override fun defineListeners() {
        on(59617, IntType.SCENERY, "enter") { p, node ->
            if (!EarlyBosses.on) { sendMessage(p, "The cavern has caved in."); return@on true }
            val way = Scorpia.WAYS.minByOrNull { it.first.getDistance(node.location) }!!
            Scorpia.crawl(p, Scorpia.landing(way.second, if (way.second.y < 10341) 2 else -2))
            true
        }
        on(59616, IntType.SCENERY, "use") { p, node ->
            val way = Scorpia.WAYS.minByOrNull { it.second.getDistance(node.location) }!!
            Scorpia.crawl(p, Scorpia.landing(way.first, if (way.first.y == 3936) 2 else -1))
            true
        }
    }
}

/** The bosses of the open world, and the bull in his pen, only in a world that has them. */
class EarlyBossSpawns : StartupListener {
    override fun startup() {
        GameWorld.Pulser.submit(object : Pulse(1) { override fun pulse(): Boolean { spawn(); return true } })
    }

    companion object {
        private val OFFSPRING = listOf(3221 to 10336, 3221 to 10340, 3221 to 10344, 3221 to 10349, 3223 to 10333, 3223 to 10347, 3224 to 10336, 3225 to 10350, 3229 to 10333, 3229 to 10350,
            3231 to 10344, 3233 to 10333, 3233 to 10350, 3234 to 10339, 3237 to 10333, 3237 to 10350, 3238 to 10344, 3241 to 10333, 3241 to 10350, 3242 to 10336, 3242 to 10347, 3244 to 10350,
            3245 to 10333, 3245 to 10337, 3245 to 10340, 3245 to 10344, 3245 to 10347)
        val PLACES: List<Pair<Int, Location>> = listOf(
            EarlyBosses.PEN_BULL to Location.create(3263, 3297, 0),
            EarlyBosses.ARCHAEOLOGIST to Location.create(2977, 3703, 0),
            EarlyBosses.FANATIC to Location.create(2979, 3846, 0),
            EarlyBosses.SCORPIA to Location.create(3233, 10341, 0),
        ) + OFFSPRING.map { (x, y) -> EarlyBosses.SCORPIA_OFFSPRING to Location.create(x, y, 0) }

        fun spawn(): List<NPC> = if (!EarlyBosses.on) emptyList() else PLACES.filter { platform.rl.PlayArea.spawns(it.second) }.map { (id, at) ->
            NPC.create(id, at).also {
                it.isWalks = true
                it.direction = Direction.SOUTH
                it.setAttribute("spawned:npc", true)
                it.init()
            }
        }
    }
}

package content.minigame.barbassault

import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import content.skill.slayer.RunePouchVarps
import content.skill.slayer.SlayerRewards
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.system.timer.impl.Disease
import core.game.system.timer.impl.PoisonImmunity
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.RegionManager
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.map.zone.ZoneType
import core.game.world.map.zone.impl.MultiwayCombatZone
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Music
import org.rs09.consts.Sounds
import platform.scaling.Scaling
import kotlin.random.Random

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - **Interface component numbers** come from the 530 cache's own texts and tooltips, read with a small JS5 reader
 *   (scratchpad `ba/js5.py`, `ba/iface.py`, `ba/if3.py`). The following were inferred from position, not from a
 *   label:
 *   - 497: the simple view is layer 70, the row by row one 60, the queen's 61; counts at 15-23, team points 25-34, own 39-48;
 *   - 490: values at 10-13, 15-18, 20-23, 25, 27-30;
 *   - 492/493: name and role rows (first five "none set" for names, next five for roles) and the wave text (26/39);
 *   - 494: text slots 0/1/2;
 *   - 495: count texts 57-69;
 *   - 488: medic icons as models 23-26;
 *   - 256: name rows 6-10.
 * - **Horn and bag variants**: 10516-10520 (attacker horn), 10526-10530 (healer horn) and 10521-10525 (collection
 *   bag) are treated as role-level variants.
 * - **Arena coordinates** come from `dump.json` placements; the start tiles (24-30, 17-18 relative) and the lobby
 *   arrival (2593,5262) and outpost return (2534,3573) are guesses. Wave-room bounds are within 6/3 of each room's
 *   ladder.
 * - **Animations and graphics**: OSRS gameval numbers (fighter, ranger, healer, runner, queen, horn 5436, machines
 *   5419/5420, spring 5407, vial 5400, trap 5416/5076, barricade 5417/5418, launcher 5075/5079, eggs
 *   863/867/876/974/975, projectiles 866/871/977-980, push-ups 872). Queen 5408-5414 matches the 530 config.
 *   Dunking an egg in a crater has no move of its own in any cache: players bend down (827). 5401 and 5402 are the
 *   poison and stun clouds' own, on their own skeletons.
 * - **Numbers**:
 *   - team base points per wave (3-11);
 *   - Penance levels are the OSRS wiki's, and the fighters' and rangers' come to the combat levels of the 2009 and
 *     2012 caches. A strength bonus gives wave 2's fighters and waves 2 and 5's rangers the max hits it lists. How far off
 *     a ranger sees a player (7, as far as it shoots), that they roam the whole arena and how long a healer wanders
 *     between two of its rounds (HEALER_REST) are guesses;
 *   - the launcher in use is cannon 5426, player 5428, eggs 867-869/876/974/975/981 and object 20246: 5075 and 5079 are an
 *     older launcher's;
 *   - an egg leaves the cannon as it kicks back (a second into its animation) and lands five to seven ticks after the
 *     shot, later further off (OSRS wiki: one every 3 to 4 seconds "depending on how far the egg must fly"); a hopper
 *     looks full once a kind has its five;
 *   - machine amounts (30 arrows, 100 elemental and 30 catalyst runes);
 *   - cave barricade lasts 100 ticks;
 *   - the logs' and the hammer's tiles are read off the OSRS wiki's two food placement pictures, which show them lying
 *     there (the logs' second tile is also a marked one in its tile markers); they come back after the 100 ticks its item
 *     pages give for both. One log makes a trap whole: its count of logs needed by wave fits two runners a log on every
 *     wave. That a barricade takes one log too is a guess;
 *   - runners: when in each six seconds they look for bait (LOOK) is worked out from the wiki's "step off as the six
 *     seconds begin"; that a runner dies two ticks after it has stopped, and the rest of a stack in the tick they eat, is
 *     read off the wiki's video of a stack kill. The pause of a runner that finds its bait gone (2 ticks) and how far bad
 *     bait sends one are guesses;
 *   - wave 10 Penance use wave 7's NPC ids (same hitpoints).
 * - **Behaviour choices**:
 *   - a bot that dies in the arena is put back at its south end, so a solo team isn't left a role short; a person
 *     who dies returns to the lobby with nothing lost;
 *   - the lobby wave cap is: a room is open up to your current wave;
 *   - after the queen, your wave resets to 1;
 *   - two attackers are allowed in a five-player team.
 * - **Sounds**: Jagex's names for them (penance_*, barbassault_*; the same ids in 2009, 2010 and OSRS) say what each is
 *   for, and most last as long as the animation they go with; 2010's fighter attack animation carries 670 itself. No
 *   public script says when each plays: the moment is inferred. The spring, the craters, the Horn of Glory and the
 *   launcher hum by themselves (the cache's own ambient sounds). Penance runners have no sound of their own, and
 *   Penance healers none for a hit or a death: the game names none. Not used: 1048 (turret_fire, the older launcher's),
 *   3308 (splat, stamping on an egg, which nobody can do here) and jingle 143 (the queen's, unused in OSRS too).
 * - **Not in 2009, so not built**: the OSRS collector converter and its conversion chance (530's reward screen lists
 *   bag size only).
 */

/**
 * [task] in [ticks], whatever those it concerns do meanwhile. The API's runTask would be the entity's own task: its next
 * step or blow calls it off, and it calls off theirs (a shot landing would stop a player fighting).
 */
internal fun later(ticks: Int, task: () -> Unit) = GameWorld.Pulser.submit(object : Pulse(ticks) {
    override fun pulse(): Boolean { task(); return true }
})

/** The Penance a wave sends, and the table of how many (out at once + held in reserve) and how tough, by wave. */
enum class Kind(val ids: IntArray) {
    FIGHTER(BarbAssault.FIGHTERS), RANGER(BarbAssault.RANGERS), HEALER(BarbAssault.HEALERS), RUNNER(BarbAssault.RUNNERS);

    /** The NPC of [wave]; wave 10's Penance are wave 7's (same hitpoints, OSRS wiki's wave table). */
    fun id(wave: Int) = ids[(if (wave == 10) 7 else wave) - 1]

    companion object {
        // OSRS wiki, Barbarian Assault/Strategies "Wave information": (initial, reserve, hitpoints) per wave 1-10
        private val TABLE = mapOf(
            FIGHTER to arrayOf(intArrayOf(2, 2, 28), intArrayOf(2, 3, 29), intArrayOf(5, 0, 32), intArrayOf(5, 1, 37), intArrayOf(3, 3, 38),
                intArrayOf(5, 1, 49), intArrayOf(5, 2, 50), intArrayOf(7, 0, 55), intArrayOf(6, 2, 56), intArrayOf(5, 2, 50)),
            RANGER to arrayOf(intArrayOf(2, 2, 20), intArrayOf(3, 1, 28), intArrayOf(3, 3, 29), intArrayOf(3, 3, 34), intArrayOf(5, 1, 41),
                intArrayOf(5, 2, 50), intArrayOf(6, 1, 50), intArrayOf(5, 3, 54), intArrayOf(7, 1, 58), intArrayOf(6, 1, 50)),
            HEALER to arrayOf(intArrayOf(2, 0, 27), intArrayOf(3, 0, 32), intArrayOf(2, 1, 37), intArrayOf(3, 1, 43), intArrayOf(4, 1, 49),
                intArrayOf(4, 2, 55), intArrayOf(4, 3, 60), intArrayOf(5, 2, 67), intArrayOf(6, 2, 76), intArrayOf(4, 3, 60)),
            RUNNER to arrayOf(intArrayOf(2, 0, 5), intArrayOf(2, 1, 5), intArrayOf(2, 2, 5), intArrayOf(3, 1, 5), intArrayOf(4, 1, 5),
                intArrayOf(4, 2, 5), intArrayOf(5, 1, 5), intArrayOf(5, 2, 5), intArrayOf(5, 4, 5), intArrayOf(5, 1, 5)))

        fun initial(k: Kind, wave: Int) = TABLE.getValue(k)[wave - 1][0]
        fun reserve(k: Kind, wave: Int) = TABLE.getValue(k)[wave - 1][1]
        fun hitpoints(k: Kind, wave: Int) = TABLE.getValue(k)[wave - 1][2]

        fun of(npcId: Int): Kind? = values().firstOrNull { npcId in it.ids }
    }
}

/** A bait or egg lying in the arena: [good] is whether it was the called bait when it was dropped. */
class Bait(val item: GroundItem, val kind: Int, val good: Boolean, val at: Int)

/** A runner's mind (OSRS wiki, Penance Runner "Mechanics"): by turns it wanders and hunts for bait, five ticks each. */
class RunnerMind {
    /** the bait it is after, until it has it or finds it gone */
    var target: Bait? = null
    /** where it is walking to with no bait in mind, and not before [walkFrom] */
    var heading: Location? = null
    var walkFrom = 0
    /** bad bait: its next hunt is skipped */
    var sick = false
    /** when it ate good bait at the trap, -1 if it hasn't: it dies there once it has stood still long enough */
    var trappedAt = -1
    /** the tile it stands on, and since when */
    var stood: Location? = null
    var stoodSince = 0
}

/** A healer's mind (OSRS wiki, Penance Healer): it goes for a player it sees, then for a runner, and so on in turn. */
class HealerMind {
    var target: Entity? = null
    var wantsPlayer = true
    var restUntil = 0
}

/**
 * One team's wave, in its own copy of the arena: region 7509 for waves 1-9, 7508 (the queen's arena, its craters,
 * mushrooms and trapdoor) for wave 10. Every arena tile below is relative to the region's south-west corner, which is
 * the same for both copies.
 */
class BASession(val wave: Int) {
    val region: DynamicRegion = DynamicRegion.create(if (wave == 10) 7508 else 7509)
    init { region.setMusicId(if (wave == 10) Music.PIRATES_OF_PENANCE_211 else Music.ASSAULT_AND_BATTERY_604) }
    val base: Location = region.baseLocation
    fun at(rx: Int, ry: Int): Location = base.transform(rx, ry, 0)
    fun rel(l: Location): Pair<Int, Int> = Pair(l.x - base.x, l.y - base.y)

    val members = LinkedHashMap<Player, Role>()
    /** arrows and runes each player took from the machines, given back on leaving */
    val given = HashMap<Player, HashMap<Int, Int>>()
    /** the logs and hammers each player came in with: any more on leaving are the arena's */
    private val brought = HashMap<Player, Map<Int, Int>>()
    /** What each one's rune pouch held as they came down. */
    private val pouched = HashMap<Player, Map<Int, Int>>()
    /** the defender's logs and hammer lying in the north of the arena */
    val materials = ArrayList<GroundItem>()
    val penance = ArrayList<NPC>()
    val runners = LinkedHashMap<NPC, RunnerMind>()
    val healers = HashMap<NPC, HealerMind>()
    /** penance healers' poison: steps left of 4,4,3,3,2,2,1,1 */
    val poison = HashMap<NPC, Int>()
    /** egg poison from the launcher's green eggs: hits of 1 left, and when the next is due */
    class EggPoison(var left: Int, var next: Int)
    val eggPoison = HashMap<NPC, EggPoison>()
    val stunnedUntil = HashMap<NPC, Int>()
    val spawned = HashMap<Kind, Int>()
    val baits = ArrayList<Bait>()
    val eggs = ArrayList<GroundItem>()
    /** the two traps' charges (0 broken), west first */
    val trapCharges = intArrayOf(2, 2)
    /** what each channel truly is this cycle, and what its caller has announced (-1 nothing yet) */
    val correct = IntArray(4)
    val called = IntArray(4) { -1 }
    /** the egg launchers' shared stock: red, green, blue, omega (five of each at most) */
    val stock = IntArray(4)
    /** the launchers' cannons, by the tile of their base */
    val cannons = HashMap<Location, NPC>()
    /** who has an egg in the air, and until when: one at a time each */
    private val firing = HashMap<Player, Int>()
    val medicUntil = HashMap<Player, Int>()
    val blocked = HashMap<Location, Int>()

    // the score: what the wave-complete screen shows
    var rangersKilled = 0; var fightersKilled = 0; var healersKilled = 0; var runnersKilled = 0
    var runnersEscaped = 0; var wrongAttacks = 0; var eggsCollected = 0; var eggsExploded = 0
    var hpHealed = 0; var wrongPoison = 0

    var queen: NPC? = null
    var queenDead = false
    val startedAt = GameWorld.ticks
    var nextCycle = GameWorld.ticks + CYCLE
    var over = false
    /** Someone left or fell: the whole team starts the wave again (OSRS wiki). */
    private var broken = false
    private var hudAt = 0

    val humans: List<Player> get() = members.keys.filter { !it.isArtificial }
    fun role(p: Player): Role? = members[p]
    fun player(role: Role): Player? = members.entries.firstOrNull { it.value == role }?.key
    fun alive(kind: Kind) = penance.filter { it.isActive && !DeathTask.isDead(it) && Kind.of(it.id) == kind }
    /** Every [kind] this wave sends, its reserve too, has come out and died. */
    fun allDead(kind: Kind) = (spawned[kind] ?: 0) >= Kind.initial(kind, wave) + Kind.reserve(kind, wave) && alive(kind).isEmpty()
    val queenOut: Boolean get() = queen != null

    // ---- start and the tick -------------------------------------------------------------------------------------

    fun start(team: Map<Player, Role>) {
        BASessions.configure(this)
        rollCalls()
        for (l in listOf(at(21, 34), at(40, 34))) if (getScenery(l)?.id == BarbAssault.EGG_LAUNCHER) {
            val cannon = NPC.create(BarbAssault.EGG_CANNON, l)
            cannon.setRespawn(false); cannon.isWalks = false; cannon.isNeverWalks = true
            cannon.direction = Direction.NORTH // to the caves, away from whoever stands at it
            cannon.init()
            cannons[l] = cannon
        }
        for ((id, x, y) in if (wave == 10) QUEEN_MATERIALS else MATERIALS) layMaterial(id, at(x, y))
        for ((p, role) in team) join(p, role)
        // the first Penance come out a few ticks after the team lands
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (over) return true
                try { tick() } catch (e: Exception) { log(this::class.java, core.tools.Log.ERR, "barbarian assault: $e") }
                return over
            }
        })
    }

    fun join(p: Player, role: Role) {
        members[p] = role
        given[p] = HashMap()
        brought[p] = BarbAssault.SUPPLIES.associateWith { BarbAssault.held(p, it) }
        pouched[p] = BarbAssault.SUPPLIES.associateWith { SlayerRewards.of(p).pouch.amount(it) }
        setAttribute(p, BASessions.ATTR, this)
        registerLogoutListener(p, BASessions.LOGOUT) { pl -> leave(pl, false); pl.location = BarbAssault.LOBBY }
        val lvl = BarbAssault.level(p, role)
        addItem(p, BarbAssault.horn(role, lvl))
        if (role == Role.COLLECTOR) addItem(p, BarbAssault.COLLECTION_BAGS[lvl - 1])
        teleport(p, at(Random.nextInt(24, 31), Random.nextInt(17, 19)))
        hopper(p)
        if (!p.isArtificial) {
            closeInterface(p) // the last wave's tally, left open
            openOverlay(p, role.overlay)
            sendMessage(p, "Wave $wave: you are the ${role.title.lowercase()}. Listen to your ${role.partner.title.lowercase()}'s calls and call to them.")
        }
        hud(p)
    }

    /** A player leaves the wave: by the ladder, by dying, by logging out. Their kit stays behind. */
    fun leave(p: Player, toLobby: Boolean) {
        if (members.remove(p) == null) return
        removeAttribute(p, BASessions.ATTR)
        clearLogoutListener(p, BASessions.LOGOUT)
        BarbAssault.strip(p, handedOut(p))
        firing.remove(p)
        if (!p.isArtificial) closeOverlay(p)
        if (!DeathTask.isDead(p)) restore(p)
        if (toLobby) teleport(p, BarbAssault.LOBBY)
        // a barbarian on the way down gets up first (see tick): out of the wave its death would no longer be the arena's
        if (humans.isEmpty()) { if (members.keys.any { DeathTask.isDead(it) }) broken = true else end(false); return }
        if (p.isArtificial || over || broken || done()) return // the last Penance already dead: the wave is won for those left
        broken = true
        for (h in humans) sendMessage(h, "${p.username} is out of the arena, so your team must start the wave again.")
    }

    fun tick() {
        val now = GameWorld.ticks
        if (now >= nextCycle) { nextCycle = now + CYCLE; rollCalls(); for (p in members.keys) hud(p); callsChanged() }
        spawnDue(now)
        blockTiles()
        for ((npc, mind) in runners.entries.toList()) if (npc.isActive && !DeathTask.isDead(npc)) runner(npc, mind, now)
        if (now % 5 == 0) poisonTicks()
        eggPoisonTicks(now)
        for ((npc, mind) in healers.entries.toList()) if (npc.isActive && !DeathTask.isDead(npc)) healer(npc, mind, now)
        if (wave == 10) queenTick(now)
        if (now >= hudAt) { hudAt = now + 3; for (p in humans) if (role(p) == Role.HEALER) hud(p) }
        medicUntil.entries.removeIf { it.value < now }
        // one who is falling falls first, while the wave still makes it a safe death: after the end it would cost them their items
        // no end while somebody is falling: out of the wave their death would no longer be safe
        if (!over && members.keys.none { DeathTask.isDead(it) }) { if (broken) end(false) else if (done()) end(true) }
    }

    // ---- calls --------------------------------------------------------------------------------------------------

    private fun rollCalls() {
        for (c in Channel.values()) {
            var next: Int
            do { next = Random.nextInt(c.labels.size) } while (next == correct[c.ordinal] && GameWorld.ticks > startedAt)
            correct[c.ordinal] = next
            called[c.ordinal] = -1
        }
    }

    private fun callsChanged() {
        for (p in humans) sendMessage(p, "<col=ff0000>The Penance have changed their weaknesses. Listen for your new call.")
    }

    /** [p] blows their horn (or the Horn of Glory) with [choice] on [channel]; only the Horn of Glory is big enough to lean into. */
    fun call(p: Player, channel: Channel, choice: Int, glory: Boolean = false) {
        called[channel.ordinal] = choice
        if (glory) animate(p, 5436)
        playAudioNearby(p, Sounds.BARBASSAULT_HORN_3302)
        val listener = members.entries.firstOrNull { it.value.hears == channel }?.key
        val text = channel.labels[choice]
        sendChat(p, text)
        sendMessage(p, "You call: $text.")
        if (listener != null && !listener.isArtificial) sendMessage(listener, "${p.username} calls: <col=ffff00>$text</col>.")
        for (m in members.keys) hud(m)
    }

    fun medic(p: Player) {
        medicUntil[p] = GameWorld.ticks + 25
        sendChat(p, "Medic!")
        sendMessage(p, "You call for a medic.")
        player(Role.HEALER)?.let { if (!it.isArtificial) sendMessage(it, "<col=ff0000>${p.username} calls for a medic!") }
        player(Role.HEALER)?.let { hud(it) }
    }

    /** What [p]'s partner has told them, or -1. */
    fun heard(p: Player): Int = role(p)?.let { called[it.hears.ordinal] } ?: -1

    /** The role's own HUD (interfaces 485-488): wave, what it hears, what it must call (yellow once called right). */
    fun hud(p: Player) {
        if (p.isArtificial) return
        val role = role(p) ?: return
        val hear = called[role.hears.ordinal].let { if (it < 0) "" else role.hears.labels[it] }
        val mine = correct[role.calls.ordinal]
        val shout = role.calls.labels[mine].let { if (called[role.calls.ordinal] == mine) "<col=ffff00>$it</col>" else it }
        val o = role.overlay
        when (role) {
            Role.ATTACKER -> {
                setInterfaceText(p, "Wave $wave", o, 2)
                val parts = hear.split("/", limit = 2)
                setInterfaceText(p, if (parts.size == 2) parts[0] + "/" else hear, o, 4)
                setInterfaceText(p, if (parts.size == 2) parts[1] else "", o, 5)
                setInterfaceText(p, shout, o, 7); setInterfaceText(p, role.partner.title, o, 9)
            }
            Role.COLLECTOR -> { setInterfaceText(p, "Wave $wave", o, 2); setInterfaceText(p, hear, o, 4); setInterfaceText(p, shout, o, 6); setInterfaceText(p, role.partner.title, o, 8) }
            Role.DEFENDER -> { setInterfaceText(p, "Wave $wave", o, 1); setInterfaceText(p, hear, o, 3); setInterfaceText(p, shout, o, 5); setInterfaceText(p, role.partner.title, o, 7) }
            Role.HEALER -> {
                setInterfaceText(p, "Wave $wave", o, 29); setInterfaceText(p, hear, o, 31); setInterfaceText(p, shout, o, 33); setInterfaceText(p, role.partner.title, o, 35)
                val mates = members.keys.filter { it !== p }
                val rows = intArrayOf(3, 9, 14, 19)
                for (i in 0 until 4) {
                    val m = mates.getOrNull(i)
                    setInterfaceText(p, m?.username ?: "", o, rows[i])
                    setInterfaceText(p, if (m == null) "" else "HP ${m.skills.lifepoints}/${m.skills.maximumLifepoints}", o, rows[i] + 1)
                    setComponentVisibility(p, o, 23 + i, m == null || medicUntil[m] == null)
                }
            }
        }
    }

    // ---- the Penance ----------------------------------------------------------------------------------------------

    private fun caveFor(kind: Kind): Location {
        // fighters and rangers come from the north-west caves, healers and runners from the north-east
        val west = kind == Kind.FIGHTER || kind == Kind.RANGER
        val caves = if (west) listOf(Pair(17, 46), Pair(23, 47)) else listOf(Pair(35, 47), Pair(41, 46))
        val open = caves.filter { (blocked[at(it.first, it.second + 1)] ?: 0) <= GameWorld.ticks }
        val c = (open.ifEmpty { caves }).random()
        return at(c.first, c.second)
    }

    private var nextSpawn = startedAt + BEAT

    private fun spawnDue(now: Int) {
        if (now < nextSpawn) return
        nextSpawn = now + BEAT
        for (k in Kind.values()) {
            val made = spawned[k] ?: 0
            val total = Kind.initial(k, wave) + Kind.reserve(k, wave)
            if (made >= total) continue
            if (alive(k).size >= Kind.initial(k, wave)) continue
            spawn(k)
        }
    }

    fun spawn(k: Kind): NPC {
        spawned[k] = (spawned[k] ?: 0) + 1
        val npc = NPC.create(k.id(wave), caveFor(k))
        npc.setRespawn(false)
        npc.isAggressive = k == Kind.FIGHTER || k == Kind.RANGER // a healer never fights: its mind sends it to players and runners
        npc.isWalks = k != Kind.RUNNER // they roam the arena; a runner is walked by its own mind
        setAttribute(npc, BASessions.ATTR, this)
        npc.init() // its levels are in npc_configs.json
        val hp = Kind.hitpoints(k, wave)
        npc.skills.setStaticLevel(Skills.HITPOINTS, hp); npc.skills.lifepoints = hp
        penance.add(npc)
        if (k == Kind.RUNNER) runners[npc] = RunnerMind().also { wander(npc, it) }
        if (k == Kind.HEALER) { npc.properties.isRetaliating = false; healers[npc] = HealerMind() }
        return npc
    }

    /** A Penance creature has died (BAPenanceBehavior): count it, drop its eggs, let a reserve out. */
    fun died(npc: NPC, killer: Entity?) {
        if (!penance.remove(npc)) return
        runners.remove(npc); healers.remove(npc); poison.remove(npc); eggPoison.remove(npc)
        when (Kind.of(npc.id)) {
            Kind.FIGHTER -> fightersKilled++
            Kind.RANGER -> rangersKilled++
            Kind.HEALER -> healersKilled++
            Kind.RUNNER -> runnersKilled++
            null -> {}
        }
        Kind.of(npc.id)?.let { k ->
            if (allDead(k)) for (p in humans) sendMessage(p, "All of the Penance ${k.name.lowercase().replaceFirstChar { it.uppercase() }}s have been killed!")
        }
        // every Penance drops two of each egg (OSRS wiki, Penance Runner/Healer drops)
        if (wave < 10 || !queenOut) for (id in BarbAssault.EGGS) repeat(2) { dropEgg(id, npc.location) }
    }

    fun dropEgg(id: Int, loc: Location): GroundItem {
        val g = GroundItem(Item(id), loc, 1000, null)
        g.forceVisible = true
        GroundItemManager.create(g)
        eggs.add(g)
        return g
    }

    /** Every 3 seconds the healers' poison bites. */
    private fun poisonTicks() {
        for ((npc, left) in poison.entries.toList()) {
            if (!npc.isActive || DeathTask.isDead(npc) || left <= 0) { poison.remove(npc); continue }
            val dmg = (left + 1) / 2 // 4,4,3,3,2,2,1,1
            npc.impactHandler.manualHit(player(Role.HEALER) ?: npc, dmg, HitsplatType.POISON)
            poison[npc] = left - 1
        }
    }

    /** A green egg's poison: 1 every 3 seconds, on a healer every 18, five times over (OSRS wiki, Green egg). */
    private fun eggPoisonTicks(now: Int) {
        for ((npc, ill) in eggPoison.entries.toList()) {
            if (!npc.isActive || DeathTask.isDead(npc) || ill.left <= 0) { eggPoison.remove(npc); continue }
            if (now < ill.next) continue
            npc.impactHandler.manualHit(npc, 1, HitsplatType.POISON)
            ill.left--; ill.next = now + eggPoisonEvery(npc)
        }
    }

    private fun eggPoisonEvery(npc: NPC) = if (Kind.of(npc.id) == Kind.HEALER) 30 else 5

    /** Held by a blue egg: it can't move, fight, or be harmed or fed. */
    fun stunned(npc: NPC): Boolean = (stunnedUntil[npc] ?: 0) > GameWorld.ticks

    /**
     * OSRS wiki, Penance Healer: it chases any player it sees and poisons them, wanders a little, then chases any runner it
     * sees and heals it to full, and starts again. With no runner about it only wanders.
     */
    private fun healer(npc: NPC, mind: HealerMind, now: Int) {
        if ((stunnedUntil[npc] ?: 0) > now) { npc.walkingQueue.reset(); return }
        val runners = alive(Kind.RUNNER)
        val about: Collection<Entity> = if (runners.isEmpty()) emptyList() else if (mind.wantsPlayer) members.keys else runners
        val t = mind.target?.takeIf { it in about && !DeathTask.isDead(it) }
            ?: if (now < mind.restUntil) null else about.filter { !DeathTask.isDead(it) && CombatSwingHandler.isProjectileClipped(npc, it, false) }.randomOrNull()
        mind.target = t
        npc.isWalks = t == null
        if (t == null) return
        npc.face(t)
        if (!npc.location.withinMaxnormDistance(t.location, 1)) {
            if (now % 2 == 0 || !npc.walkingQueue.isMoving) forceWalk(npc, t.location, "smart")
            return
        }
        npc.walkingQueue.reset()
        if (t is Player) {
            animate(npc, 5390)
            playGlobalAudio(npc.location, Sounds.PENANCE_HEALER_POISON_674)
            if (!t.isPoisonImmune && !hasTimerActive<PoisonImmunity>(t)) {
                t.impactHandler.manualHit(npc, 2, HitsplatType.POISON)
                applyPoison(t, npc, 10) // which bites for 2 at first
            }
        } else {
            animate(npc, 5391)
            playGlobalAudio(npc.location, Sounds.PENANCE_HEALER_HEAL_673)
            t.graphics(Graphics(864))
            t.skills.lifepoints = t.skills.maximumLifepoints
            eggPoison.remove(t) // "unless healed" (OSRS wiki, Green egg)
        }
        npc.face(null)
        mind.target = null
        mind.wantsPlayer = !mind.wantsPlayer
        mind.restUntil = now + HEALER_REST
    }

    /** The healer role's poisoned food on a Penance healer. True when it was the right food. */
    fun poisonHealer(p: Player, npc: NPC, food: Int): Boolean {
        if (stunned(npc)) { sendMessage(p, "It's stunned: it can't eat until it comes round."); return false }
        val right = BarbAssault.POISON_FOOD[correct[Channel.POISON.ordinal]] == food
        removeItem(p, food)
        animate(p, 832) // holding it out; 5390 is the Penance healer's own attack, on its own skeleton
        if (!right) {
            if (wave < 10) wrongPoison++
            sendMessage(p, "<col=ff0000>That's the wrong type of poisoned food to use! Penalty!")
            return false
        }
        npc.graphics(Graphics(863))
        npc.impactHandler.manualHit(p, 4, HitsplatType.POISON)
        poison[npc] = 8
        return true
    }

    // ---- runners --------------------------------------------------------------------------------------------------

    private val escape: Location get() = at(29, 13)
    val traps: Array<Location> get() = arrayOf(at(15, 33), at(45, 34))

    /** The tiles people stand on, which no runner steps on to (see [blockTiles]), and where each person last was. */
    private val standing = HashMap<Player, Location>()
    private val blocking = HashSet<Location>()

    /**
     * A runner can't step on to a tile a person stands on. Someone else who walks off that tile, or runs over it, opens it
     * again until whoever still stands there steps off and back on (OSRS wiki, Strategies "Multi-killing"). Of the
     * barbarians only the defender does: the others neither block a runner nor open a tile, for they run all over the
     * arena, which would undo a defender's work.
     */
    private fun blockTiles() {
        val moved = members.filter { (p, role) -> (!p.isArtificial || role == Role.DEFENDER) && standing[p] != p.location }.keys
        for (p in moved) { standing[p]?.let { blocking.remove(it) }; blocking.remove(p.walkingQueue.footPrint) }
        for (p in moved) { blocking.add(p.location); standing[p] = p.location }
        for (p in standing.keys.filter { it !in members }) standing.remove(p)?.let { blocking.remove(it) }
    }

    /**
     * All runners keep the wave's time: [LOOK] ticks into each six seconds they look for bait, and five ticks later they
     * wander off if they have none in mind.
     */
    private fun runner(npc: NPC, mind: RunnerMind, now: Int) {
        if (mind.stood != npc.location) { mind.stood = npc.location; mind.stoodSince = now }
        if (mind.trappedAt >= 0) { trapped(npc, mind, now); return }
        if ((stunnedUntil[npc] ?: 0) > now) { npc.walkingQueue.reset(); return }
        // on any tile beside the cave's mouth, a corner included: no step leads in from one
        if (npc.location.withinMaxnormDistance(escape, 1)) { escaped(npc); return }
        val clock = (now - startedAt) % BEAT
        if (clock == LOOK) { if (mind.sick) mind.sick = false else look(npc)?.let { mind.target = it; mind.heading = null } }
        else if (clock == LOOK + BEAT / 2 && mind.target == null) wander(npc, mind)
        val b = mind.target
        if (b == null) {
            val to = mind.heading ?: return
            if (now < mind.walkFrom) return
            if (npc.location == to) mind.heading = null
            else if (to == escape) { if (!npc.walkingQueue.hasPath()) forceWalk(npc, to, "smart") }
            else step(npc, to)
            return
        }
        val gone = b !in baits || !b.item.isActive || b.item.isRemoved
        if (npc.location == b.item.location && (!gone || clock == LOOK)) { eat(npc, mind, b, now, clock); return }
        if (gone) { lost(mind, b, now, clock); return }
        step(npc, b.item.location)
    }

    /** The bait [npc] goes for (OSRS wiki, Penance Runner "Hunting State"), or null when none is near enough to smell. */
    private fun look(npc: NPC): Bait? {
        val range = BarbAssault.lureRange(player(Role.DEFENDER)?.let { BarbAssault.level(it, Role.DEFENDER) } ?: 1)
        val seen = baits.filter { it.item.isActive && !it.item.isRemoved && CombatSwingHandler.isProjectileClipped(npc, it.item, false) }
        if (seen.none { it.item.location.withinDistance(npc.location, range) }) return null
        // food that near sets it looking through the 8 by 8 zones about its own, north-east, east, south-east, north, its
        // own and so on to south-west; the last dropped in the first with any wins
        fun zone(l: Location) = Pair((l.x shr 3) - (npc.location.x shr 3), (l.y shr 3) - (npc.location.y shr 3))
        return seen.filter { zone(it.item.location).let { (x, y) -> x in -1..1 && y in -1..1 } }
            .maxWithOrNull(compareBy({ zone(it.item.location).first }, { zone(it.item.location).second }, { it.at }))
    }

    /** Up to five tiles, mostly south toward the lure cave, now and then toward a trap column; at the south wall, for the cave. */
    private fun wander(npc: NPC, mind: RunnerMind) {
        val r = Random.nextInt(6)
        mind.walkFrom = 0
        mind.heading = when {
            rel(npc.location).second <= 16 -> escape
            r < 4 -> npc.location.transform(0, -5, 0)
            r == 4 -> npc.location.transform(-5, 0, 0)
            else -> npc.location.transform(5, 0, 0)
        }
    }

    /**
     * One step toward [to], as an NPC walks: slantwise while it is off both ways, else straight, and never round anything
     * in the way, be it a rock or somebody standing there.
     */
    private fun step(npc: NPC, to: Location) {
        val dx = Integer.signum(to.x - npc.location.x); val dy = Integer.signum(to.y - npc.location.y)
        npc.walkingQueue.reset()
        for ((x, y) in listOf(Pair(dx, dy), Pair(dx, 0), Pair(0, dy)).distinct()) {
            if (x == 0 && y == 0) continue
            val next = npc.location.transform(x, y, 0)
            if (next in blocking || !Direction.getDirection(x, y).canMoveFrom(next.z, npc.location.x, npc.location.y) { z, cx, cy -> RegionManager.getClippingFlag(z, cx, cy) }) continue
            npc.walkingQueue.addPath(next.x, next.y)
            return
        }
    }

    /**
     * Another had the bait first, or it was picked up. While it was wandering it gathers itself, then goes on to where the
     * bait lay; while hunting it stands there, and wanders off next (OSRS wiki, Penance Runner "Food Interactions").
     */
    private fun lost(mind: RunnerMind, b: Bait, now: Int, clock: Int) {
        mind.target = null
        if (clock in LOOK until LOOK + BEAT / 2) return
        mind.heading = b.item.location
        mind.walkFrom = now + 2
    }

    /**
     * Runners that come to a pile just as they all look for bait each take one off it, and so go together; at any other
     * moment the first has the bait they were all after and the rest find it gone, until they next look.
     */
    private fun eat(npc: NPC, mind: RunnerMind, wanted: Bait, now: Int, clock: Int) {
        val b = if (wanted in baits) wanted
            else baits.lastOrNull { it.item.location == npc.location && it.item.isActive && !it.item.isRemoved } ?: return lost(mind, wanted, now, clock)
        mind.target = null
        baits.remove(b)
        GroundItemManager.destroy(b.item)
        animate(npc, 5103)
        if (!b.good) {
            npc.sendChat("Blughhhh.")
            // north until it next wanders, or south from north of the traps, where there is little north left
            val south = rel(npc.location).second > traps[1].y - base.y
            mind.heading = npc.location.transform(0, if (south) -10 else 10, 0)
            mind.walkFrom = 0
            mind.sick = true
            return
        }
        npc.sendChat("Chomp, chomp.")
        // "When a runner eats good food on any tile adjacent or on top of the trap, it dies" (OSRS wiki, Strategies)
        if (trapBeside(npc.location) >= 0) { mind.trappedAt = now; trapped(npc, mind, now) }
    }

    private fun trapBeside(l: Location) = traps.indexOfFirst { l.withinMaxnormDistance(it, 1) }

    /** When each trap last went off: one charge does for every runner that dies in that tick. */
    private val sprung = intArrayOf(-1, -1)

    /** The trap has a runner once it has stood still two ticks: at once if it was waiting there before it ate. */
    private fun trapped(npc: NPC, mind: RunnerMind, now: Int) {
        npc.walkingQueue.reset()
        if (now - mind.stoodSince < 2) return
        mind.trappedAt = -1
        val t = trapBeside(npc.location)
        if (t < 0) return
        if (sprung[t] != now) {
            if (trapCharges[t] == 0) return // broken: it lives, and goes on as after any good bait
            sprung[t] = now
            trapCharges[t]--
            setTrap(t)
            playGlobalAudio(traps[t], Sounds.BARBASSAULT_TRAP_1046)
        }
        npc.sendChat("Urghhh!")
        npc.impactHandler.manualHit(player(Role.DEFENDER) ?: npc, npc.skills.lifepoints, HitsplatType.NORMAL)
    }

    private fun escaped(npc: NPC) {
        if (wave < 10) runnersEscaped++
        for (p in humans) sendMessage(p, "<col=ff0000>A Penance runner has escaped into the lure cave!")
        penance.remove(npc); runners.remove(npc)
        npc.clear()
        // a new runner takes its place (OSRS wiki: a new runner will respawn to take its place)
        spawned[Kind.RUNNER] = (spawned[Kind.RUNNER] ?: 1) - 1
    }

    fun trapAt(loc: Location): Int = traps.indexOfFirst { it.x == loc.x && it.y == loc.y }

    fun setTrap(i: Int) {
        val loc = traps[i]
        val obj = getScenery(loc) ?: return
        val id = BarbAssault.RUNNER_TRAPS[2 - trapCharges[i]]
        if (obj.id != id) replaceScenery(obj, id, -1)
        animateScenery(getScenery(loc) ?: return, 5076)
    }

    /** A log or the hammer laid at [where]; once taken, another comes in its place. */
    private fun layMaterial(id: Int, where: Location) {
        val g = object : GroundItem(Item(id), where) {
            override fun isActive() = true // it lies there until it is taken
            override fun isPrivate() = false
            override fun isAutoSpawn() = true
            override fun respawn() {
                materials.remove(this)
                if (!over) later(Scaling.respawn(MATERIAL_RESPAWN)) { if (!over) layMaterial(id, where) }
            }
        }
        materials.add(g)
        GroundItemManager.create(g)
    }

    /** What the arena gave [p], to be taken back: from the machines, and what they hold beyond what they brought; their rune pouch goes back to what it held. */
    private fun handedOut(p: Player): Map<Int, Int> {
        val own = brought.remove(p) ?: emptyMap()
        val got = given.remove(p) ?: emptyMap()
        val pouch = SlayerRewards.of(p).pouch
        if (pouched.remove(p)?.count { (id, n) -> pouch.take(id, pouch.amount(id) - n) > 0 } ?: 0 > 0) RunePouchVarps.send(p)
        return BarbAssault.SUPPLIES.associateWith { maxOf(got[it] ?: 0, BarbAssault.held(p, it) - (own[it] ?: 0)) }
    }

    /**
     * Whether [p] has a hammer and a log for a repair; they are told if not. A barbarian always has: it doesn't fetch them,
     * its bait trail would be left to run out meanwhile.
     */
    fun canBuild(p: Player): Boolean {
        if (p.isArtificial || BarbAssault.MATERIALS.all { inInventory(p, it) }) return true
        sendMessage(p, "You need a hammer and some logs to do that. You can find them at the north end of the arena.")
        return false
    }

    /** The log a repair takes, as it is finished; the hammer is kept. */
    fun spendLog(p: Player): Boolean = p.isArtificial || removeItem(p, Item(BarbAssault.LOGS))

    /** The defender mends trap [t], whole again for one log. */
    fun fixTrap(p: Player, t: Int) {
        if (!canBuild(p)) return
        lock(p, 3)
        animate(p, 5416)
        playAudioNearby(p, Sounds.BARBASSAULT_BUILD_TRAPDOOR_3298)
        runTask(p, 3) {
            if (over || trapCharges[t] == 2 || !spendLog(p)) return@runTask
            trapCharges[t] = 2; setTrap(t); sendMessage(p, "You repair the trap.")
        }
    }

    /** The defender boards up a cave mouth, or mends the boards the Penance broke; they break it down again before long. */
    fun barricade(p: Player, cave: Location) {
        if (!canBuild(p)) return
        lock(p, 4)
        animate(p, 5417)
        playAudioNearby(p, Sounds.BARBASSAULT_BUILD_3297)
        runTask(p, 4) {
            val open = getScenery(cave)
            if (over || open == null || open.id == BarbAssault.PENANCE_CAVES[1] || !spendLog(p)) return@runTask
            replaceScenery(open, BarbAssault.PENANCE_CAVES[1], -1)
            val until = GameWorld.ticks + 100
            blocked[cave] = until
            sendMessage(p, "You block the cave mouth. The Penance will break it down before long.")
            // the Penance smash the barricade from inside; one demolished and built anew since has its own time
            later(100) {
                val boards = getScenery(cave)
                if (over || blocked[cave] != until || boards?.id != BarbAssault.PENANCE_CAVES[1]) return@later
                animateScenery(boards, 5418)
                playGlobalAudio(boards.location, Sounds.BARBASSAULT_SMASH_3306)
                replaceScenery(boards, BarbAssault.PENANCE_CAVES[2], -1)
            }
        }
    }

    /** The defender drops a bait: it stays good or bad whatever the call does later. */
    fun dropBait(p: Player, bait: Int, where: Location = p.location) {
        val kind = BarbAssault.BAIT.indexOf(bait)
        val good = kind == correct[Channel.BAIT.ordinal]
        val g = GroundItem(Item(bait), where, 1000, null)
        g.forceVisible = true
        GroundItemManager.create(g)
        baits.add(Bait(g, kind, good, GameWorld.ticks))
    }

    // ---- eggs and the launcher --------------------------------------------------------------------------------------

    /** The collector picks up an egg: the called colour goes in the bag; any other explodes in their hands. */
    fun takeEgg(p: Player, g: GroundItem): Boolean {
        val colour = BarbAssault.EGGS.indexOf(g.id)
        if (role(p) != Role.COLLECTOR && g.id != BarbAssault.YELLOW_EGG) { sendMessage(p, "Only the collector picks up the eggs."); return true }
        if (!g.isActive || g.isRemoved) return true
        if (g.id == BarbAssault.YELLOW_EGG) {
            if (!hasSpaceFor(p, Item(g.id))) { sendMessage(p, "You don't have enough inventory space."); return true }
            GroundItemManager.destroy(g); eggs.remove(g); addItem(p, g.id); return true
        }
        if (colour != correct[Channel.EGG.ordinal]) {
            GroundItemManager.destroy(g); eggs.remove(g)
            if (wave < 10) eggsExploded++
            p.graphics(Graphics(HAND_BURSTS[colour.coerceAtLeast(0)]))
            playAudioNearby(p, Sounds.BARBASSAULT_EGG_EXPLODE_1044)
            impact(p, 5)
            sendMessage(p, "The egg explodes in your hands!")
            return true
        }
        val bag = BarbAssault.COLLECTION_BAGS.firstOrNull { inInventory(p, it) }
        val inBag = getAttribute(p, BASessions.BAG, 0)
        val size = BarbAssault.bagSize(BarbAssault.level(p, Role.COLLECTOR))
        GroundItemManager.destroy(g); eggs.remove(g)
        eggsCollected++
        if (bag != null && inBag < size) {
            setAttribute(p, BASessions.BAG, inBag + 1)
            setAttribute(p, BASessions.BAG + ":" + g.id, getAttribute(p, BASessions.BAG + ":" + g.id, 0) + 1)
            sendMessage(p, "You put the egg in your collection bag.")
        } else if (!addItem(p, g.id)) {
            eggsCollected--
            dropEgg(g.id, p.location)
            sendMessage(p, "You don't have enough inventory space.")
        }
        return true
    }

    /** Eggs from the collector's bag back into their pack, as many as fit. */
    fun emptyBag(p: Player) {
        var moved = 0
        for (id in BarbAssault.EGGS) {
            var n = getAttribute(p, BASessions.BAG + ":" + id, 0)
            while (n > 0 && addItem(p, id)) { n--; moved++ }
            setAttribute(p, BASessions.BAG + ":" + id, n)
        }
        setAttribute(p, BASessions.BAG, (getAttribute(p, BASessions.BAG, 0) - moved).coerceAtLeast(0))
        sendMessage(p, if (moved == 0) "Your collection bag is empty." else "You empty $moved egg${if (moved == 1) "" else "s"} from your collection bag.")
    }

    fun bagContents(p: Player): String {
        val r = getAttribute(p, BASessions.BAG + ":" + BarbAssault.RED_EGG, 0)
        val g = getAttribute(p, BASessions.BAG + ":" + BarbAssault.GREEN_EGG, 0)
        val b = getAttribute(p, BASessions.BAG + ":" + BarbAssault.BLUE_EGG, 0)
        return "Your collection bag holds: $r red, $g green and $b blue egg${if (r + g + b == 1) "" else "s"}."
    }

    /** The collector loads an egg into the launchers (both share one stock, five of each at most). */
    fun load(p: Player, egg: Int): Boolean {
        val slot = when (egg) { BarbAssault.RED_EGG -> 0; BarbAssault.GREEN_EGG -> 1; BarbAssault.BLUE_EGG -> 2; BarbAssault.OMEGA_EGG -> 3; else -> return false }
        if (role(p) != Role.COLLECTOR) { sendMessage(p, "Only the collector loads the egg launcher."); return true }
        var n = 0
        while (stock[slot] < 5 && removeItem(p, egg)) { stock[slot]++; n++ }
        if (n > 0) { playAudioNearby(p, Sounds.BARBASSAULT_LOAD_EGG_3304); hoppers() }
        sendMessage(p, if (n == 0) "The egg launcher can't hold any more of those." else "You load $n egg${if (n == 1) "" else "s"} into the egg launcher.")
        return true
    }

    /**
     * Fires an egg from the launcher (interface 495): [egg] 0 red (explosive), 1 green (poison), 2 blue (stun), 3 omega;
     * [kind] the creature to aim at, or null for the queen.
     */
    fun fire(p: Player, egg: Int, kind: Kind?): Boolean {
        val cannon = cannonNear(p) ?: run { sendMessage(p, "You need to be at the egg launcher to fire it."); return false }
        if (stock[egg] <= 0) { sendMessage(p, "The egg launcher has no eggs of that colour."); return false }
        // one egg at a time each, until it lands; omega eggs have no such wait (OSRS wiki, Egg launcher)
        if (egg != 3 && reloading(p)) return false
        val target: NPC = if (egg == 3 || kind == null) {
            val q = queen?.takeIf { it.isActive && !DeathTask.isDead(it) } ?: run { sendMessage(p, "There is nothing to shoot."); return false }
            if (egg != 3) { sendMessage(p, "Only an omega egg will hurt the Penance Queen."); return false }
            // "The penance queen is immune until they are dead": the normal Penance, not her or her spawn (OSRS wiki, Strategies)
            if (Kind.values().any { alive(it).isNotEmpty() }) { sendMessage(p, "The queen is protected while her Penance live."); return false }
            q
        } else {
            alive(kind).filter { !stunned(it) }.minByOrNull { it.location.getDistance(p.location) }
                ?: run { sendMessage(p, "There are no ${kind.name.lowercase()}s to aim at."); return false }
        }
        stock[egg]--
        hoppers()
        val flight = 4 + (cannon.location.getDistance(target.centerLocation) / 10).toInt().coerceAtMost(2)
        firing[p] = GameWorld.ticks + 1 + flight
        p.faceLocation(cannon.location)
        animate(p, 5428)
        playAudioNearby(p, Sounds.BARBASSAULT_FIRE_EGG_3301)
        cannon.faceLocation(target.centerLocation)
        animate(cannon, 5426)
        Projectile.create(cannon, target, EGG_FLIGHTS[egg], 28, 20, 50, 30 * (1 + flight), 25, 32).send()
        later(1 + flight) { if (!over && target.isActive && !DeathTask.isDead(target)) land(p, egg, target) }
        return true
    }

    /** An egg comes down on [target]. */
    private fun land(p: Player, egg: Int, target: NPC) {
        if (egg != 3 && stunned(target)) return // held by a blue egg that landed first
        playGlobalAudio(target.location, EGG_SOUNDS[egg], radius = 15) // as far as an area sound goes: eggs fly
        when (egg) {
            0 -> { // explosive: 3, and 0 or 1 on the Penance around, no more on each than on the one before (Mod Ash, 2019-07-15)
                blast(target.location, target)
                target.impactHandler.manualHit(p, 3, HitsplatType.NORMAL)
                var splash = 1
                for (o in penance.toList()) {
                    if (o === target || !o.isActive || DeathTask.isDead(o) || stunned(o) || o.id == BarbAssault.QUEEN || !o.location.withinDistance(target.location, 3)) continue
                    splash = Random.nextInt(splash + 1)
                    o.impactHandler.manualHit(p, splash, HitsplatType.NORMAL)
                }
            }
            1 -> {
                target.graphics(Graphics(876))
                target.impactHandler.manualHit(p, 1, HitsplatType.NORMAL)
                eggPoison[target] = EggPoison(5, GameWorld.ticks + eggPoisonEvery(target))
            }
            2 -> { // held for 6 seconds, as long as the stars (981) turn
                target.graphics(Graphics(974))
                later(1) { if (stunned(target)) target.graphics(Graphics(981, 96)) }
                stunnedUntil[target] = GameWorld.ticks + STUN
                target.properties.combatPulse.stop(); target.walkingQueue.reset()
                target.locks.lock(STUN)
            }
            3 -> {
                target.graphics(Graphics(975))
                playGlobalAudio(target.location, Sounds.PENANCE_QUEEN_HIT_677, radius = 15)
                target.impactHandler.manualHit(p, OMEGA_DAMAGE.random(), HitsplatType.NORMAL)
            }
        }
    }

    /** Whether [p]'s last egg is still in the air: until it lands only an omega egg can be fired. */
    fun reloading(p: Player): Boolean = (firing[p] ?: 0) > GameWorld.ticks

    private fun cannonNear(p: Player): NPC? = cannons.values.firstOrNull { it.location.withinDistance(p.location, 3) }

    /** The explosion of a red egg; where something already stands on the tile it is placed by, the red cloud instead. */
    private fun blast(l: Location, target: NPC) {
        val corner = l.transform(-1, -1, 0)
        if (getScenery(corner) == null) SceneryBuilder.add(Scenery(BarbAssault.EGG_BLAST, corner, 10, 0), 3)
        else target.graphics(Graphics(868))
    }

    /** How full the hoppers look: empty, half full, or full once a kind has its five (when it turns full is a guess). */
    private fun hopper(p: Player) {
        if (p.isArtificial) return
        setVarbit(p, BarbAssault.HOPPER_VARBIT, if (stock.all { it <= 0 }) 0 else if (stock.any { it >= 5 }) 2 else 1)
    }

    /** The eggs have changed: everybody's hoppers, and the launcher's screen of whoever has it open. */
    private fun hoppers() {
        for (m in members.keys) {
            hopper(m)
            if (BAInterfaces.isOpen(m, BAInterfaces.LAUNCHER)) BAInterfaces.launcherCounts(m, this)
        }
    }

    // ---- healing ----------------------------------------------------------------------------------------------------

    /** The healer's vial on a teammate: hitpoints by the healer's level, poison cured, a little run energy. */
    fun heal(healer: Player, target: Player, vial: Int): Boolean {
        val dose = BarbAssault.VIALS.indexOf(vial)
        if (dose <= 0) { sendMessage(healer, "The vial is empty. Fill it at the healer spring."); return true }
        val lvl = BarbAssault.level(healer, Role.HEALER)
        val before = target.skills.lifepoints
        core.api.heal(target, BarbAssault.vialHeal(lvl))
        target.settings.setRunEnergy(minOf(100.0, target.settings.runEnergy + 15.0 + 5 * lvl))
        curePoison(target)
        val gained = target.skills.lifepoints - before
        hpHealed += gained
        replaceSlot(healer, healer.inventory.getSlot(Item(vial)), Item(BarbAssault.VIALS[dose - 1]))
        animate(healer, 5400)
        sendMessage(healer, "You heal ${target.username} for $gained hitpoints.")
        if (!target.isArtificial) sendMessage(target, "${healer.username} heals you.")
        medicUntil.remove(target)
        return true
    }

    // ---- the queen (wave 10) ------------------------------------------------------------------------------------------

    private var nextQueenAct = 0
    private var nextYellow = 0
    private var nextSpawnling = 0

    private fun queenTick(now: Int) {
        val others = penance.any { it.isActive && !DeathTask.isDead(it) && it.id != BarbAssault.QUEEN && it.id != BarbAssault.QUEEN_SPAWN }
        val allOut = Kind.values().all { (spawned[it] ?: 0) >= Kind.initial(it, wave) + Kind.reserve(it, wave) }
        if (queen == null && !queenDead && ((allOut && !others) || now - startedAt >= QUEEN_DELAY)) {
            val q = NPC.create(BarbAssault.QUEEN, at(30, 31))
            q.setRespawn(false)
            setAttribute(q, BASessions.ATTR, this)
            q.init()
            q.skills.setStaticLevel(Skills.HITPOINTS, QUEEN_HP); q.skills.lifepoints = QUEEN_HP
            animate(q, 5414)
            getScenery(at(30, 31))?.let { animateScenery(it, 5077) }
            for (p in humans) playAudio(p, Sounds.BARBASSAULT_TRAPDOOR_1047) // the whole arena hears it
            queen = q; penance.add(q)
            nextYellow = now + 10; nextQueenAct = now + 6; nextSpawnling = now + 30
            for (p in humans) sendMessage(p, "<col=ff0000>The Penance Queen rises from the trapdoor!")
            return
        }
        val q = queen ?: return
        if (!q.isActive || DeathTask.isDead(q)) return
        if (now >= nextYellow) { nextYellow = now + 10; playGlobalAudio(q.centerLocation, Sounds.BARBASSAULT_LAY_EGG_3303); dropEgg(BarbAssault.YELLOW_EGG, q.location.transform(Random.nextInt(-1, 2), Random.nextInt(-1, 2), 0)) }
        if (now >= nextSpawnling && penance.count { it.id == BarbAssault.QUEEN_SPAWN && it.isActive } < 2) {
            nextSpawnling = now + 40
            val s = NPC.create(BarbAssault.QUEEN_SPAWN, q.location.transform(2, -2, 0))
            s.setRespawn(false); s.isAggressive = true
            setAttribute(s, BASessions.ATTR, this)
            s.init()
            playGlobalAudio(s.location, Sounds.PENANCE_SPAWN_SPAWN_684)
            penance.add(s)
        }
        if (now >= nextQueenAct) {
            nextQueenAct = now + 6
            val close = members.keys.filter { it.location.withinDistance(q.location, 2) }
            if (close.isNotEmpty()) {
                val v = close.random()
                animate(q, 5411); q.faceLocation(v.location)
                playGlobalAudio(q.centerLocation, Sounds.PENANCE_QUEEN_ATTACK_675)
                v.impactHandler.manualHit(q, Random.nextInt(0, 14), HitsplatType.NORMAL)
            } else {
                animate(q, 5413); q.graphics(Graphics(870))
                for (p in humans) playAudio(p, Sounds.PENANCE_QUEEN_RANGE_678)
                for (v in members.keys) {
                    if (!v.location.withinDistance(q.location, 20)) continue
                    Projectile.create(q, v, 871).send()
                    later(2) {
                        if (over || v !in members) return@later // out of the wave a death is no longer safe
                        v.graphics(Graphics(872))
                        playAudio(v, Sounds.PENANCE_QUEEN_RANGE_IMPACT_669) // each hears their own: one for everybody would be five at once
                        // "maximising ranged defence ... to withstand attacks from the Penance Queen" (OSRS wiki, Strategies): armour turns it
                        val hit = if (CombatStyle.RANGE.swingHandler.isAccurateImpact(q, v, CombatStyle.RANGE)) Random.nextInt(0, 14) else 0
                        v.impactHandler.manualHit(q, hit, HitsplatType.NORMAL) }
                }
            }
        }
    }

    // ---- the end ----------------------------------------------------------------------------------------------------

    private fun done(): Boolean {
        if (wave == 10) return queenDead
        val allOut = Kind.values().all { (spawned[it] ?: 0) >= Kind.initial(it, wave) + Kind.reserve(it, wave) }
        return allOut && penance.none { it.isActive } // one still falling is not counted yet (see died): it goes on the score first
    }

    fun queenKilled() { queenDead = true }

    /**
     * Team points for the wave: a base for the wave less the team's penalties (OSRS wiki, Points and Penalties), by the
     * wave-complete screen's rows: runners past, rangers, fighters, healers and runners killed, hitpoints healed, wrong
     * poison, eggs, failed attacks. The base is shared over the four kinds killed; the screen draws the penalties' minus.
     */
    fun teamRows(): IntArray {
        val base = BASE_POINTS[wave]
        return intArrayOf(minOf(10, 3 * runnersEscaped), (base + 3) / 4, (base + 2) / 4, (base + 1) / 4, base / 4, 0,
            minOf(10, wrongPoison / 4), 0, minOf(10, (wrongAttacks - 1).coerceAtLeast(0)))
    }

    fun teamPoints(): Int = if (wave == 10) 0 else total(teamRows()).coerceAtLeast(0)

    /** One role's own points for the wave (the OSRS wiki's formulas), by the same rows. */
    fun roleRows(role: Role): IntArray {
        val r = IntArray(9)
        when (role) {
            Role.ATTACKER -> { r[1] = (rangersKilled - 1).coerceAtLeast(0); r[2] = (fightersKilled - 1).coerceAtLeast(0); r[8] = minOf(10, (wrongAttacks - 1).coerceAtLeast(0)) }
            Role.COLLECTOR -> r[7] = ((eggsCollected - eggsExploded).coerceIn(0, 60) / 4.35).toInt()
            Role.DEFENDER -> { r[4] = (runnersKilled * 1.8).toInt(); r[0] = minOf(10, 3 * runnersEscaped) }
            Role.HEALER -> { r[3] = (healersKilled * 0.7).toInt(); r[5] = minOf(28, hpHealed / 18); r[6] = minOf(10, wrongPoison / 4) }
        }
        return r
    }

    fun rolePoints(role: Role): Int = total(roleRows(role))

    private fun total(rows: IntArray) = rows.sum() - 2 * (rows[0] + rows[6] + rows[8])

    fun end(won: Boolean) {
        if (over) return
        over = true
        for (n in penance.toList()) if (n.isActive) n.clear()
        for (c in cannons.values) c.clear()
        cannons.clear(); firing.clear()
        penance.clear(); runners.clear(); healers.clear()
        for (b in baits) GroundItemManager.destroy(b.item)
        for (e in eggs) if (e.isActive) GroundItemManager.destroy(e)
        for (m in materials.toList()) GroundItemManager.destroy(m) // over: none comes back
        baits.clear(); eggs.clear(); materials.clear()
        val team = LinkedHashMap(members)
        if (won) for ((p, role) in team) reward(p, role)
        for (p in team.keys.toList()) {
            members.remove(p)
            removeAttribute(p, BASessions.ATTR)
            clearLogoutListener(p, BASessions.LOGOUT)
            BarbAssault.strip(p, handedOut(p))
            removeAttribute(p, BASessions.BAG)
            for (id in BarbAssault.EGGS) removeAttribute(p, BASessions.BAG + ":" + id)
            if (!p.isArtificial) closeOverlay(p)
            restore(p)
            if (!p.isArtificial) sendMessage(p, "You are fully healed.")
        }
        BASessions.ended(this, team, won)
    }

    /**
     * However a wave ends, won, lost or left, it leaves the whole team, barbarians too, ready for the next: hitpoints, prayer, run energy and special attack full, poison
     * and disease gone, drained levels back (a boosted one is kept). Asked for by players; no OSRS source tells of it.
     */
    private fun restore(p: Player) {
        for (s in 0 until Skills.NUM_SKILLS) {
            if (s == Skills.HITPOINTS || s == Skills.PRAYER) continue
            if (p.skills.getLevel(s) < p.skills.getStaticLevel(s)) p.skills.setLevel(s, p.skills.getStaticLevel(s))
        }
        if (p.skills.lifepoints < p.skills.maximumLifepoints) p.skills.lifepoints = p.skills.maximumLifepoints
        if (p.skills.prayerPoints < p.skills.getStaticLevel(Skills.PRAYER)) p.skills.rechargePrayerPoints()
        p.settings.setSpecialEnergy(100)
        p.settings.updateRunEnergy(-100.0)
        curePoison(p)
        removeTimer<Disease>(p)
        p.impactHandler.setDisabledTicks(4) // an arrow still in the air when the wave ended does nothing
    }

    private fun reward(p: Player, role: Role) {
        if (p.isArtificial) return
        BATrackerVarps.won(p, this)
        playJingle(p, VICTORY)
        if (wave == 10) {
            BarbAssault.addPoints(p, role, 80)
            for (r in Role.values()) if (r != role) BarbAssault.addPoints(p, r, 5)
            BarbAssault.addQueenKill(p)
            BarbAssault.setWave(p, 1)
            BAInterfaces.queenComplete(p, role, this)
            sendMessage(p, "Congratulations! You have killed the Penance Queen. Your Barbarian Assault wave is now: 1")
            return
        }
        val team = teamPoints()
        val own = rolePoints(role)
        val total = (team + own).coerceAtLeast(0)
        BarbAssault.addPoints(p, role, total)
        if (BarbAssault.wave(p) <= wave) BarbAssault.setWave(p, wave + 1)
        BAInterfaces.waveComplete(p, role, this, team, own, total)
        sendMessage(p, "Wave $wave complete! You gain $total ${role.title} Honour Points.")
    }

    companion object {
        /** The calls change every 30 seconds of the 2009 game: 50 ticks. */
        const val CYCLE = 50
        /** A wave goes by six seconds: Penance come out, and runners look for bait, once in each (OSRS wiki, Advanced strategies). */
        const val BEAT = 10
        /**
         * When in each six seconds runners look for bait. The wiki has a defender step off the pile as the six seconds begin:
         * a tick for the step, one for the runners' own.
         */
        const val LOOK = 3
        const val HEALER_REST = 8 // ticks
        /** "Honourable Victory!": a wave completed (OSRS wiki, Jingles). */
        const val VICTORY = 142
        /** An egg from the launcher landing: red explodes, green poisons, blue stuns, the omega egg's blast. */
        val EGG_SOUNDS = intArrayOf(Sounds.BARBASSAULT_EGG_EXPLODE_1044, Sounds.BARBASSAULT_POISON_3305, Sounds.BARBASSAULT_STUN_3309, Sounds.BARBASSAULT_ATOMIC_3296)
        /** The same colours bursting in the hands: red, green, blue. */
        val HAND_BURSTS = intArrayOf(868, 867, 869)
        /** The logs and the hammer, and where they lie: waves 1 to 9, and the queen's arena. */
        private val MATERIALS = listOf(Triple(BarbAssault.LOGS, 28, 47), Triple(BarbAssault.LOGS, 29, 46), Triple(BarbAssault.HAMMER, 32, 42))
        private val QUEEN_MATERIALS = listOf(Triple(BarbAssault.LOGS, 29, 47), Triple(BarbAssault.LOGS, 30, 46), Triple(BarbAssault.HAMMER, 32, 42))
        private const val MATERIAL_RESPAWN = 100
        /** The eggs in flight: red, green, blue, omega. */
        val EGG_FLIGHTS = intArrayOf(978, 977, 979, 980)
        /** OSRS wiki, Penance Queen and Omega egg: 250 hitpoints, 30 to 39 an egg, so about eight. */
        const val QUEEN_HP = 250
        /** A blue egg holds a creature for 6 seconds (OSRS wiki), ticks. */
        const val STUN = 10
        val OMEGA_DAMAGE = 30..39
        /** Wave 10: the queen comes up when her Penance are dead or four minutes (400 ticks) have passed. */
        const val QUEEN_DELAY = 400
        /** Team points per wave before penalties (index = wave). Guessed: the wiki gives only the role formulas. */
        val BASE_POINTS = intArrayOf(0, 3, 4, 5, 6, 7, 8, 9, 10, 11, 0)
    }
}

/** Every running wave, the arena zone they share, and what happens when a wave ends. */
object BASessions {
    const val ATTR = "ba:session"
    const val LOGOUT = "barbassault"
    const val BAG = "ba:bag"
    val running = ArrayList<BASession>()
    private var zoneConfigured = false

    fun of(e: Entity?): BASession? = e?.let { getAttribute<BASession?>(it, ATTR, null) }

    fun configure(s: BASession) {
        if (!zoneConfigured) { ZoneBuilder.configure(ArenaZone); zoneConfigured = true }
        ArenaZone.registerRegion(s.region.id)
        MultiwayCombatZone.getInstance().registerRegion(s.region.id)
        running.add(s)
    }

    /** Starts [wave] for [team] (people and the bots filling their empty roles). */
    fun start(wave: Int, team: Map<Player, Role>): BASession {
        val s = BASession(wave)
        s.start(team)
        return s
    }

    fun ended(s: BASession, team: Map<Player, Role>, won: Boolean) {
        running.remove(s)
        val next = if (won && s.wave < 10) s.wave + 1 else 0
        BALobby.afterWave(team, next)
    }

    /** The arena: a safe death, no attacking teammates, the Penance only for their own role. */
    object ArenaZone : MapZone("barbarian assault arena", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.FOLLOWERS) {
        init { setZoneType(ZoneType.BARBARIAN_ASSAULT.id) }

        override fun death(e: Entity, killer: Entity?): Boolean {
            val p = e as? Player ?: return false
            val s = of(p) ?: return false
            if (p.isArtificial) {
                // a bot that falls is back on its feet at the arena's south end, so a solo team is never a role short
                runTask(p, 1) { p.fullRestore(); if (of(p) === s) teleport(p, s.at(27, 17)) }
                p.properties.teleportLocation = s.at(27, 17)
                return true
            }
            s.leave(p, false)
            p.properties.teleportLocation = BarbAssault.LOBBY
            sendMessage(p, "You have been defeated. You return to the lobby.")
            return true
        }

        override fun continueAttack(e: Entity, target: core.game.node.Node, style: core.game.node.entity.combat.CombatStyle, message: Boolean): Boolean {
            if (e is Player && target is Player) return false
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val p = e as? Player ?: return true
            val s = of(p) ?: return true
            if (!logout) runTask(p, 1) { if (of(p) === s && p.location.regionId != s.region.id) s.leave(p, false) }
            return true
        }
    }
}

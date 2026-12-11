package content.quest.summersend

import content.data.Quests
import content.data.skill.SkillingTool
import content.skill.summoning.SummoningPouch
import content.skill.summoning.Pet
import core.api.*
import core.api.utils.PlayerCamera
import core.game.dialogue.DialogueLabeller
import core.game.node.entity.Entity
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * The Beast's realm for Summer's End: one private copy per visit of the Spirit Realm's farm (the map at 2880-3007 x
 * 4224-4351, the real farm moved by -287,+550) and the cave above it (2880-3007 x 4352-4415, plane 0: the quest's own
 * copy of the Corporeal Beast's lair, with the cursed roots, the five fire pits, the soft soil and the five graves).
 * Everything that happens in it is the player's alone (rule M3): the Beast, the elders, the pyres, the holes, the core.
 *
 * What lasts between visits is what 2009 kept: the stage, lit pyres, trapped cores and landed backlashes. Unlit logs on
 * the pits go when the visit ends. A death in the realm is safe.
 *
 * Spirit of Summer owns the Spirit Realm's portals and Jennica's ring: this quest only takes the
 * player in through Summer and out by the realm's edge, the cave's exit or a death.
 */
object BeastRealm {
    private val SOURCE = ZoneBorders(2880, 4224, 3008, 4416)
    private const val SRC_X = 2880
    private const val SRC_Y = 4224

    /** Summer by the farm's portal in the real world, where the realm lets the player out. */
    val REAL_FARM: Location = Location.create(3231, 3733, 0)
    /** Outside the cave in the real world (the lair exit's own landing). */
    val REAL_CAVE: Location = Location.create(3214, 3782, 0)

    // ---- ids ----
    const val SUMMER_REAL = 8135
    const val SUMMER_REALM = 8114
    const val ERIK = 8115
    const val JALLEK = 8117
    const val MERANEK = 8119
    const val ERIK_CAVE = 8136
    const val JALLEK_CAVE = 8137
    const val MERANEK_CAVE = 8138
    /** The elders' coloured souls in the graves (the cache's second model of each: 40934, 40935, 40933). */
    const val ERIK_SOUL = 8116
    const val JALLEK_SOUL = 8118
    const val MERANEK_SOUL = 8120
    const val BEAST = 8128          // whole, in the farm and the first room
    const val BEAST_OPEN = 8130     // the chest plate shattered: the second room
    const val BEAST_WEAK = 8131     // the third room
    const val DARK_CORE = 8126
    val ELDERS = intArrayOf(ERIK, JALLEK, MERANEK, ERIK_CAVE, JALLEK_CAVE, MERANEK_CAVE, ERIK_SOUL, JALLEK_SOUL, MERANEK_SOUL)
    val BEASTS = intArrayOf(BEAST, 8129, BEAST_OPEN, BEAST_WEAK, 8132)

    const val ENTRANCE_OPEN = 37749
    const val ENTRANCE_REAL = 38815
    const val ENTRANCE_SPIRIT = 38816
    const val EXIT = 37928
    const val PASSAGE = 37929
    const val CORPSE = 38810
    val ROOTS = intArrayOf(38846, 38848, 38850, 37959, 37961, 37963)
    const val FIRE_PIT = 37970
    /** A pit with one to five loads of logs (38817-38821) and the lit pyre (38827: the white-recoloured fire). */
    val PIT_LOGS = intArrayOf(FIRE_PIT, 38817, 38818, 38819, 38820, 38821)
    const val PIT_LIT = 38827
    val PITS_ALL = intArrayOf(FIRE_PIT, 38817, 38818, 38819, 38820, 38821, 38822, 38823, 38824, 38825, 38826, 38827, 38828)
    const val SOFT_SOIL = 37969
    const val HOLE = 37968
    /** The five graves as the map has them, and the same graves with their Bless option. */
    val GRAVES_PLAIN = intArrayOf(37971, 37973, 37975, 37977, 37979)
    val GRAVES_BLESS = intArrayOf(38829, 38831, 38830, 38832, 38833)

    // ---- source tiles (the cache's own placements) ----
    private fun at(x: Int, y: Int) = Location.create(x, y, 0)
    private val FARM_ARRIVE = at(2944, 4285)
    private val CAVE_MOUTH = at(2917, 4335)
    private val OUTSIDE_CAVE = at(2919, 4331)
    private val ROOM1_ARRIVE = at(2886, 4373)
    private val ROOM1_BEAST = at(2898, 4396)
    private val ROOM2_BEAST = at(2940, 4380)
    private val ROOM3_BEAST = at(2985, 4382)
    private val PASSAGE_1 = at(2918, 4382)
    private val PASSAGE_2 = at(2971, 4382)
    val PITS = arrayOf(at(2893, 4388), at(2894, 4402), at(2900, 4393), at(2906, 4403), at(2911, 4386))
    val SOIL = arrayOf(at(2928, 4383), at(2933, 4371), at(2933, 4392), at(2941, 4366), at(2941, 4398), at(2948, 4398), at(2949, 4369), at(2955, 4389), at(2956, 4377))
    /** Gravestone 37971 and the markers 37973, 37975, 37977, 37979. */
    val GRAVES = arrayOf(at(2987, 4391), at(2994, 4386), at(2980, 4386), at(2990, 4378), at(2984, 4378))
    /** The Beast's beat north of the farm, walked anticlockwise (2009: "patrolling counterclockwise in a big rectangle"). */
    private val PATROL = arrayOf(at(2922, 4302), at(2962, 4302), at(2962, 4328), at(2922, 4328))

    // ---- animations and spot animations (the cache's Summer's End range; see the report for which are inferred) ----
    const val ANIM_CAST = 10053      // the Beast's bolt (its frame group 2463, shared with the Corporeal Beast)
    const val ANIM_DEVOUR = 10059
    const val ANIM_RECOIL = 10386
    const val ANIM_BEND = 10388
    const val ANIM_CHARGE = 10410
    const val ANIM_DEATH = 10385
    const val ANIM_CORE_OUT = 10387  // the dark core's frame group 2538
    const val ANIM_CORE_TRAPPED = 10394
    const val ANIM_COLLAPSE = 7391   // the cave mouth caving in
    const val GFX_DEVOUR = 1738      // "corporal beast eats summoning creature"
    const val GFX_BOLT = 1824
    const val GFX_SPLIT = 1823
    const val GFX_LAND = 1825
    const val GFX_MERANEK = 1810
    const val GFX_JALLEK_SPELL = 1829
    const val GFX_JALLEK_HIT = 1830
    /** Per elder (Erik red, Jallek yellow, Meranek blue): a soul in a grave, the Beast charging, its release, its shots. */
    val GFX_SOUL = intArrayOf(1805, 1808, 1807)
    val GFX_CHARGE = intArrayOf(1817, 1818, 1816)
    val GFX_RELEASE = intArrayOf(1820, 1819, 1821)
    val GFX_SHOT = intArrayOf(1814, 1813, 1815)
    val ELDER_NAME = arrayOf("Erik", "Jallek", "Meranek")

    const val ATTR_RUN = "summersend:run"
    const val ATTR_OWNER = "summersend:owner"
    /** Live answers for quest_helper ({attr:...} in the guide): which grave to bless right now, and where the core is. */
    const val ATTR_BLESS_NOW = "summersend:bless-now"
    const val ATTR_FOLLOWING = "summersend:following"
    private const val LOGOUT = "summersend:realm"

    enum class Room { FARM, FIRE, CORE, GRAVES, DONE }

    /** One visit. */
    class Run(val base: Location, val borders: ZoneBorders) {
        var room = Room.FARM
        var fighting = false
        var beast: NPC? = null
        val npcs = ArrayList<NPC>()
        var summer: NPC? = null
        var tick = 0
        var nextAttack = 0
        var askedAt = -100
        // the lure
        var corner = 0
        var following = false
        var caughtAt = -100
        var shovedAt = -100
        // the first room
        val logs = IntArray(5)
        var striking = false
        // the second room
        var bolts = 0
        var core: NPC? = null
        var coreReturning = 0
        var coreTrapped = false
        val holes = HashMap<Int, Int>()          // soil index -> tick the hole collapses
        // the third room
        val soulAt = intArrayOf(0, 2, 4)         // grave index each elder's soul is in
        val souls = arrayOfNulls<NPC>(3)
        var charging = -1                        // elder colour being charged, or -1
        var chargeEnds = 0
        var destroyed = false
        fun local(source: Location): Location = base.transform(source.x - SRC_X, source.y - SRC_Y, source.z)
        fun source(local: Location): Location = Location.create(local.x - base.x + SRC_X, local.y - base.y + SRC_Y, local.z)
    }

    fun current(player: Player): Run? = getAttribute<Run?>(player, ATTR_RUN, null)
    fun inRealm(player: Player) = current(player)?.let { it.borders.insideBorder(player.location) } == true

    // ---- going in and out ----

    private var zoneConfigured = false

    /** Summer takes the player in: to the veil at the start, to the farm while luring, outside the cave at the end. */
    fun enter(player: Player) {
        end(player, null)
        val regions = DynamicRegion.create(SOURCE)
        if (regions.size > 1) regions[0].link(*regions.drop(1).toTypedArray())
        if (!zoneConfigured) { ZoneBuilder.configure(RealmZone); zoneConfigured = true }
        for (region in regions) RealmZone.registerRegion(region.id)
        val base = regions[0].baseLocation
        val run = Run(base, ZoneBorders(base.x, base.y, base.x + 127, base.y + 191))
        setAttribute(player, ATTR_RUN, run)
        registerLogoutListener(player, LOGOUT) { p -> end(p, null); p.location = REAL_FARM }
        restoreObjects(player, run)
        val stage = SummersEnd.stage(player)
        when {
            stage >= SummersEnd.DESTROYED -> { outsideScene(player, run); teleport(player, run.local(OUTSIDE_CAVE.transform(0, -1, 0))) }
            else -> {
                spawnFarm(player, run)
                if (stage < SummersEnd.ROOM_FIRE) spawnBeast(player, run, BEAST, Room.FARM, run.local(PATROL[0]))
                else spawnRoomBeast(player, run)
                teleport(player, run.local(FARM_ARRIVE))
            }
        }
        submitWorldPulse(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (current(player) !== run || !player.isActive) return true
                tick(player, run)
                return false
            }
        })
        if (stage == SummersEnd.STARTED) runTask(player, 2) {
            if (current(player) === run) {
                val meranek = run.npcs.firstOrNull { it.id == MERANEK } ?: return@runTask
                DialogueLabeller.open(player, VeilDialogue(player.name), meranek)
            }
        }
    }

    /** Ends the visit. [to] is where the player goes, or null to leave them be. */
    fun end(player: Player, to: Location?) {
        val run = current(player)
        if (run != null) {
            removeAttribute(player, ATTR_RUN)
            removeAttribute(player, ATTR_BLESS_NOW)
            removeAttribute(player, ATTR_FOLLOWING)
            clearLogoutListener(player, LOGOUT)
            for (npc in run.npcs) if (npc.isActive) npc.clear()
            run.npcs.clear()
            run.beast?.let { if (it.isActive) it.clear() }
            run.core?.let { if (it.isActive) it.clear() }
            for (s in run.souls) s?.let { if (it.isActive) it.clear() }
            PlayerCamera(player).reset()
        }
        if (to != null) teleport(player, to)
    }

    fun leaveToRealWorld(player: Player) {
        fade(player)
        end(player, REAL_FARM)
    }

    private fun fade(player: Player) {
        player.interfaceManager.closeOverlay()
        player.interfaceManager.openOverlay(core.game.component.Component(Components.FADE_FROM_BLACK_170))
    }

    // ---- what the visit's objects show ----

    private fun replace(run: Run, source: Location, id: Int) {
        val obj = getScenery(run.local(source)) ?: return
        if (obj.id != id) SceneryBuilder.replace(obj, obj.transform(id))
    }

    private fun restoreObjects(player: Player, run: Run) {
        val lit = getAttribute(player, SummersEnd.ATTR_PYRES, 0)
        for (i in PITS.indices) if (lit and (1 shl i) != 0) replace(run, PITS[i], PIT_LIT)
    }

    private fun spawn(run: Run, id: Int, at: Location, owner: Player): NPC {
        val npc = NPC.create(id, at)
        npc.isRespawn = false
        npc.isWalks = false
        npc.isNeverWalks = true
        npc.init()
        setAttribute(npc, ATTR_OWNER, owner.username)
        run.npcs.add(npc)
        return npc
    }

    fun npc(run: Run, id: Int): NPC? = run.npcs.firstOrNull { it.id == id && it.isActive }

    private fun spawnFarm(player: Player, run: Run) {
        spawn(run, MERANEK, run.local(at(2942, 4287)), player)
        spawn(run, JALLEK, run.local(at(2946, 4287)), player)
        spawn(run, ERIK, run.local(at(2944, 4288)), player)
        run.summer = spawn(run, SUMMER_REALM, run.local(at(2945, 4283)), player)
        when (SummersEnd.stage(player)) {
            SummersEnd.ROOM_FIRE -> spawn(run, MERANEK_CAVE, run.local(at(2889, 4374)), player)
            SummersEnd.ROOM_CORE -> spawn(run, JALLEK_CAVE, run.local(at(2925, 4384)), player)
            SummersEnd.ROOM_GRAVES -> spawn(run, ERIK_CAVE, run.local(at(2977, 4384)), player)
        }
    }

    private fun spawnBeast(player: Player, run: Run, id: Int, room: Room, at: Location) {
        run.beast?.let { if (it.isActive) it.clear() }
        val beast = NPC.create(id, at)
        beast.isRespawn = false
        beast.isWalks = false
        beast.isNeverWalks = true
        beast.isAggressive = false
        beast.init()
        setAttribute(beast, ATTR_OWNER, player.username)
        run.beast = beast
        run.room = room
        run.fighting = false
    }

    private fun spawnRoomBeast(player: Player, run: Run) {
        when (SummersEnd.stage(player)) {
            SummersEnd.ROOM_FIRE -> spawnBeast(player, run, BEAST, Room.FIRE, run.local(ROOM1_BEAST))
            SummersEnd.ROOM_CORE -> spawnBeast(player, run, BEAST_OPEN, Room.CORE, run.local(ROOM2_BEAST))
            SummersEnd.ROOM_GRAVES -> { spawnBeast(player, run, BEAST_WEAK, Room.GRAVES, run.local(ROOM3_BEAST)); setupGraves(player, run) }
        }
    }

    /** Which part of the realm a source tile is in: the farm below the cave, then the cave's three rooms west to east. */
    fun roomAt(src: Location): Room = when {
        src.y < 4352 -> Room.FARM
        src.x < PASSAGE_1.x + 2 -> Room.FIRE
        src.x < PASSAGE_2.x + 2 -> Room.CORE
        else -> Room.GRAVES
    }

    private fun centre(npc: NPC): Location = npc.location.transform(2, 2, 0)
    private fun near(a: Location, b: Location, d: Int) = a.z == b.z && Math.abs(a.x - b.x) <= d && Math.abs(a.y - b.y) <= d

    // ---- the cave's doors (routed here from WildernessPlugin, which owns go-through on 37749, 37928 and 37929) ----

    /** True when the realm handled the click. */
    @JvmStatic fun goThrough(player: Player, node: core.game.node.Node): Boolean {
        val run = current(player) ?: return false
        if (!run.borders.insideBorder(node.location)) return false
        val src = run.source(node.location)
        when (node.id) {
            ENTRANCE_OPEN, ENTRANCE_SPIRIT -> enterCave(player, run)
            EXIT -> {
                fade(player)
                end(player, REAL_CAVE)
            }
            PASSAGE -> passage(player, run, src)
            else -> return false
        }
        return true
    }

    private fun enterCave(player: Player, run: Run) {
        val stage = SummersEnd.stage(player)
        if (getVarbit(player, SummersEnd.VARBIT_CAVE) == 0) return
        if (stage == SummersEnd.LURE) {
            val beast = run.beast
            if (!run.following || beast == null || !near(centre(beast), player.location, 16)) {
                sendMessage(player, "You should lure the Beast in here first.")
                return
            }
            if (run.tick - run.caughtAt <= 1) sendMessage(player, "The Beast devours your familiar as you head through the cave entrance, but you are lucky and the beast follows you in.")
            SummersEnd.setStage(player, SummersEnd.ROOM_FIRE)
            run.following = false
            removeAttribute(player, ATTR_FOLLOWING)
            fade(player)
            teleport(player, run.local(ROOM1_ARRIVE))
            spawnBeast(player, run, BEAST, Room.FIRE, run.local(ROOM1_BEAST))
            val meranek = spawn(run, MERANEK_CAVE, run.local(at(2889, 4374)), player)
            runTask(player, 2) { if (current(player) === run) DialogueLabeller.open(player, MeranekRoomDialogue(player.name), meranek) }
            return
        }
        if (stage < SummersEnd.LURE) return
        fade(player)
        teleport(player, run.local(ROOM1_ARRIVE))
    }

    private fun passage(player: Player, run: Run, src: Location) {
        val east = player.location.x < run.local(src).x
        val stage = SummersEnd.stage(player)
        val first = src.x == PASSAGE_1.x
        if (east) {
            val needs = if (first) SummersEnd.ROOM_CORE else SummersEnd.ROOM_GRAVES
            if (stage < needs) { sendMessage(player, "The Beast is still in this chamber."); return }
        }
        teleport(player, player.location.transform(if (east) 4 else -4, 0, 0))
        if (!east) return
        // into the room where the Beast waits: its elder speaks at once
        if (first && stage == SummersEnd.ROOM_CORE && !run.fighting) {
            val jallek = npc(run, JALLEK_CAVE) ?: spawn(run, JALLEK_CAVE, run.local(at(2925, 4384)), player)
            runTask(player, 1) { if (current(player) === run) DialogueLabeller.open(player, JallekRoomDialogue(player.name), jallek) }
        } else if (!first && stage == SummersEnd.ROOM_GRAVES && !run.fighting) {
            val erik = npc(run, ERIK_CAVE) ?: spawn(run, ERIK_CAVE, run.local(at(2977, 4384)), player)
            if (npc(run, JALLEK_CAVE) == null) spawn(run, JALLEK_CAVE, run.local(at(2977, 4382)), player)
            if (npc(run, MERANEK_CAVE) == null) spawn(run, MERANEK_CAVE, run.local(at(2977, 4380)), player)
            runTask(player, 1) { if (current(player) === run) DialogueLabeller.open(player, ErikRoomDialogue(player.name), erik) }
        }
    }

    /** "No, I'm not ready": out of the room again, to the cave's mouth or the previous room's passage. */
    fun notReady(player: Player) {
        val run = current(player) ?: return
        fade(player)
        when (run.room) {
            Room.FIRE -> end(player, REAL_CAVE)
            Room.CORE -> teleport(player, run.local(PASSAGE_1.transform(-2, 1, 0)))
            Room.GRAVES -> teleport(player, run.local(PASSAGE_2.transform(-2, 1, 0)))
            else -> {}
        }
    }

    /** "Yes, I am": the Beast turns on the player. */
    fun begin(player: Player) {
        val run = current(player) ?: return
        run.fighting = true
        run.nextAttack = run.tick + 4
        if (run.room == Room.GRAVES) {
            for (id in intArrayOf(ERIK_CAVE, JALLEK_CAVE, MERANEK_CAVE)) npc(run, id)?.let { it.clear(); run.npcs.remove(it) }
            setupGraves(player, run)
        }
    }

    // ---- every tick of the visit ----

    private fun tick(player: Player, run: Run) {
        run.tick++
        if (!SummersEnd.hasRing(player)) {
            sendMessage(player, "You get forced out of the Beast's realm as the ring is destroyed.")
            leaveToRealWorld(player)
            return
        }
        val beast = run.beast?.takeIf { it.isActive } ?: return
        // the Beast cannot reach into another room: a player who steps back through a passage gets a breather
        if (run.room != Room.FARM && roomAt(run.source(player.location)) != run.room) return
        when (run.room) {
            Room.FARM -> lure(player, run, beast)
            Room.FIRE -> if (run.fighting) fireRoom(player, run, beast)
            Room.CORE -> if (run.fighting) coreRoom(player, run, beast)
            Room.GRAVES -> if (run.fighting) graveRoom(player, run, beast)
            Room.DONE -> {}
        }
    }

    // ---- the lure, in the farm ----

    private fun blueCharm(familiar: NPC): Boolean {
        val pouch = SummoningPouch.get((familiar as? content.skill.summoning.Familiar)?.pouchId ?: return false) ?: return false
        return pouch.items.any { it.id == Items.BLUE_CHARM_12163 }
    }

    private fun lure(player: Player, run: Run, beast: NPC) {
        val stage = SummersEnd.stage(player)
        val c = centre(beast)
        if (near(c, player.location, 3) && run.tick - run.shovedAt > 3) {
            run.shovedAt = run.tick
            shove(player, beast, "The Beast isn't interested in fighting you, and shoves you out of its way.")
        }
        if (stage != SummersEnd.LURE) { patrol(run, beast); return }
        val fm = player.familiarManager
        val familiar = if (fm.hasFamiliar() && fm.familiar !is Pet) fm.familiar else null
        if (familiar == null || !familiar.isActive) {
            if (run.following) { run.following = false; removeAttribute(player, ATTR_FOLLOWING) }
            patrol(run, beast)
            return
        }
        val dist = Math.max(Math.abs(c.x - familiar.location.x), Math.abs(c.y - familiar.location.y))
        if (!blueCharm(familiar)) {
            if (dist <= 6) {
                devour(beast, familiar, player)
                sendMessage(player, "The Spirit Beast devoured your familiar!")
                val line = "The Beast appears to be too familiar with that type of soul from the experience with the discs. You should try some other kind."
                run.summer?.let { sendChat(it, line) }
                sendMessage(player, "Summer Bonde: <col=0000FF>$line</col>")
            } else patrol(run, beast)
            return
        }
        if (!run.following && dist <= 8) {
            run.following = true
            setAttribute(player, ATTR_FOLLOWING, true)
            face(beast, familiar)
        }
        if (!run.following) { patrol(run, beast); return }
        if (dist <= 3) {
            devour(beast, familiar, player)
            run.following = false
            run.caughtAt = run.tick
            removeAttribute(player, ATTR_FOLLOWING)
            sendMessage(player, "You're too late, the Spirit Beast has already caught your familiar!")
            return
        }
        if (run.tick % 2 == 0) forceWalk(beast, familiar.location, "smart")
    }

    private fun patrol(run: Run, beast: NPC) {
        val corner = run.local(PATROL[run.corner])
        if (near(beast.location, corner, 1)) run.corner = (run.corner + 1) % PATROL.size
        else if (run.tick % 3 == 0 && !beast.walkingQueue.isMoving) forceWalk(beast, corner, "smart")
    }

    private fun devour(beast: NPC, familiar: NPC, player: Player) {
        animate(beast, ANIM_DEVOUR)
        sendGraphics(Graphics(GFX_DEVOUR), familiar.location)
        player.familiarManager.dismiss()
    }

    private fun shove(player: Player, beast: NPC, message: String) {
        sendMessage(player, message)
        val c = centre(beast)
        val dx = Integer.signum(player.location.x - c.x).let { if (it == 0) 1 else it }
        val dy = Integer.signum(player.location.y - c.y)
        forceWalk(player, player.location.transform(dx * 2, dy * 2, 0), "clip")
        impact(player, RandomFunction.random(5, 15), ImpactHandler.HitsplatType.NORMAL)
    }

    // ---- the Beast's bolts (first and second room) ----

    /** A black bolt at where the player stands, that lands and splits into [splits] more on tiles nearby. */
    private fun bolt(player: Player, run: Run, beast: NPC, splits: Int, spread: Int) {
        val from = centre(beast)
        val target = player.location
        animate(beast, ANIM_CAST)
        face(beast, player)
        spawnProjectile(from, target, GFX_BOLT, 80, 0, 10, 70, 15)
        runTask(player, 3) {
            if (current(player) !== run) return@runTask
            sendGraphics(Graphics(GFX_LAND), target)
            hitIfOn(player, target)
            val tiles = (1..splits).map { target.transform(RandomFunction.random(-spread, spread + 1), RandomFunction.random(-spread, spread + 1), 0) }
            for (t in tiles) spawnProjectile(target, t, GFX_SPLIT, 0, 0, 0, 40, 30)
            runTask(player, 2) {
                if (current(player) !== run) return@runTask
                for (t in tiles) { sendGraphics(Graphics(GFX_LAND), t); hitIfOn(player, t) }
            }
        }
    }

    private fun hitIfOn(player: Player, tile: Location) {
        if (player.location.x == tile.x && player.location.y == tile.y) impact(player, RandomFunction.random(45, 106), ImpactHandler.HitsplatType.NORMAL)
    }

    // ---- the first room: pyres for Meranek ----

    private fun fireRoom(player: Player, run: Run, beast: NPC) {
        if (run.striking) return
        val hits = Integer.bitCount(getAttribute(player, SummersEnd.ATTR_PYRES, 0))
        if (run.tick >= run.nextAttack) {
            bolt(player, run, beast, 3, 1 + hits)
            run.nextAttack = run.tick + Math.max(4, 7 - hits)
        } else if (run.tick % 4 == 0 && !near(centre(beast), player.location, 6)) {
            forceWalk(beast, player.location, "smart")
        }
    }

    fun pitIndex(run: Run, scenery: Scenery): Int = PITS.indexOfFirst { run.local(it) == scenery.location }

    fun chop(player: Player, node: Scenery): Boolean {
        val run = current(player)
        if (run == null || SummersEnd.stage(player) < SummersEnd.ROOM_FIRE) {
            sendMessage(player, "These roots are too damp and rotten to be of any use.")
            return true
        }
        val hatchet = SkillingTool.getHatchet(player)
        if (hatchet == null) { sendMessage(player, "You need a hatchet to chop these roots."); return true }
        if (getStatLevel(player, Skills.WOODCUTTING) < SummersEnd.WOODCUTTING) { sendMessage(player, "You need a Woodcutting level of ${SummersEnd.WOODCUTTING} to chop these roots."); return true }
        if (freeSlots(player) == 0) { sendMessage(player, "Your inventory is too full to hold any more logs."); return true }
        sendMessage(player, "You swing your hatchet at the tree.")
        queueScript(player, 1, core.game.interaction.QueueStrength.WEAK) { _ ->
            if (current(player) !== run || !near(player.location, node.location, 2)) return@queueScript stopExecuting(player)
            animate(player, hatchet.animation)
            val chance = 30 + getStatLevel(player, Skills.WOODCUTTING) / 2 + hatchet.level / 2
            if (RandomFunction.random(100) < chance) {
                addItem(player, Items.CURSED_WILLOW_LOGS_13756)
                sendMessage(player, "You get some cursed willow logs.")
                if (freeSlots(player) == 0) return@queueScript stopExecuting(player)
            }
            return@queueScript delayScript(player, 4)
        }
        return true
    }

    fun addLogs(player: Player, pit: Scenery): Boolean {
        val run = current(player)
        if (run == null || !run.borders.insideBorder(pit.location)) {
            sendMessage(player, "Starting a big fire here would probably fill the cave with smoke, which wouldn't be too good.")
            return true
        }
        val i = pitIndex(run, pit)
        if (i < 0 || pit.id == PIT_LIT) return true
        if (run.logs[i] >= 5) { sendMessage(player, "The pyre is already built up enough to set fire to it."); return true }
        if (!removeItem(player, Item(Items.CURSED_WILLOW_LOGS_13756))) return true
        animate(player, 832)
        run.logs[i]++
        replace(run, PITS[i], PIT_LOGS[run.logs[i]])
        sendMessage(player, "You add logs to the pyre.")
        return true
    }

    fun light(player: Player, pit: Scenery): Boolean {
        val run = current(player)
        if (run == null || !run.borders.insideBorder(pit.location)) {
            sendMessage(player, "Starting a big fire here would probably fill the cave with smoke, which wouldn't be too good.")
            return true
        }
        val i = pitIndex(run, pit)
        if (i < 0 || pit.id == PIT_LIT) return true
        if (run.logs[i] < 5) { sendMessage(player, "Your pyre is not built up enough to set fire to it."); return true }
        animate(player, 733)
        run.logs[i] = 0
        replace(run, PITS[i], PIT_LIT)
        sendMessage(player, "The pyre burns a brilliant, otherworldly white.")
        val beast = run.beast
        // a pyre lit while Meranek is already striking burns for nothing (2009: "will not count towards the 3 needed")
        if (run.room != Room.FIRE || !run.fighting || run.striking || beast == null) return true
        meranekStrike(player, run, beast, i)
        return true
    }

    private fun meranekStrike(player: Player, run: Run, beast: NPC, pit: Int) {
        run.striking = true
        val pyre = run.local(PITS[pit])
        forceWalk(beast, pyre.transform(-2, 2, 0), "smart")
        look(player, pyre, 600)
        runWorldTask(4) {
            if (current(player) !== run) return@runWorldTask
            face(beast, pyre)
            animate(beast, ANIM_RECOIL)
            val meranek = npc(run, MERANEK_CAVE)
            meranek?.let { teleport(it, centre(beast).transform(-3, 0, 0)); face(it, beast); animate(it, 390) }
            sendGraphics(Graphics(GFX_MERANEK), centre(beast))
            SummersEnd.setFlag(player, SummersEnd.ATTR_PYRES, 1 shl pit)
        }
        runWorldTask(8) {
            if (current(player) !== run) return@runWorldTask
            PlayerCamera(player).reset()
            run.striking = false
            npc(run, MERANEK_CAVE)?.let { teleport(it, run.local(at(2889, 4374))) }
            if (Integer.bitCount(getAttribute(player, SummersEnd.ATTR_PYRES, 0)) >= 3) {
                sendMessage(player, "The Beast seems to have had enough for now and walks deeper into the cave.")
                SummersEnd.setStage(player, SummersEnd.ROOM_CORE)
                retreat(player, run, beast, PASSAGE_1) { spawnBeast(player, run, BEAST_OPEN, Room.CORE, run.local(ROOM2_BEAST)) }
            }
        }
    }

    private fun retreat(player: Player, run: Run, beast: NPC, passage: Location, then: () -> Unit) {
        run.fighting = false
        run.room = Room.DONE
        forceWalk(beast, run.local(passage), "smart")
        runTask(player, 6) { if (current(player) === run) { if (beast.isActive) beast.clear(); then() } }
    }

    private fun look(player: Player, at: Location, height: Int) {
        val cam = PlayerCamera(player)
        cam.panTo(player.location.x, player.location.y, height, 100)
        cam.rotateTo(at.x, at.y, height / 2, 100)
    }

    // ---- the second room: the dark core for Jallek ----

    private fun coreRoom(player: Player, run: Run, beast: NPC) {
        val trapped = getAttribute(player, SummersEnd.ATTR_TRAPPED, 0)
        // holes fall in
        val it = run.holes.entries.iterator()
        while (it.hasNext()) {
            val (i, until) = it.next()
            if (run.tick >= until && !(run.coreTrapped && run.core?.location == run.local(SOIL[i]))) {
                replace(run, SOIL[i], SOFT_SOIL)
                sendMessage(player, "One of the holes you've dug has collapsed.")
                it.remove()
            }
        }
        val core = run.core?.takeIf { it.isActive }
        if (core == null) {
            if (run.tick >= run.nextAttack) {
                bolt(player, run, beast, 3, 2 + trapped)
                run.bolts++
                run.nextAttack = run.tick + Math.max(3, 6 - trapped)
                if (run.bolts >= 4 + 2 * trapped) {
                    run.bolts = 0
                    val out = NPC.create(DARK_CORE, centre(beast).transform(-3, 0, 0))
                    out.isRespawn = false
                    out.isWalks = false
                    out.init()
                    animate(out, ANIM_CORE_OUT)
                    run.core = out
                    run.coreReturning = 0
                    sendMessage(player, "<col=004A00>The dark core has come out of the Beast!</col>")
                }
            }
            return
        }
        if (run.coreTrapped) return
        val toPlayer = run.coreReturning <= 0 && near(core.location, player.location, 10)
        if (run.coreReturning > 0) run.coreReturning--
        val goal = if (toPlayer) player.location else centre(beast)
        if (!toPlayer && near(core.location, centre(beast), 2)) {
            // the Beast takes it back: wait for it to get loose again
            core.clear(); run.core = null
            return
        }
        if (toPlayer && near(core.location, player.location, 1)) {
            sendMessage(player, "You feel a sudden surge of pain running through your body as the dark core comes in contact with you.")
            impact(player, RandomFunction.random(10, 31), ImpactHandler.HitsplatType.NORMAL)
            run.coreReturning = 6
            return
        }
        val next = core.location.transform(Integer.signum(goal.x - core.location.x), Integer.signum(goal.y - core.location.y), 0)
        val hole = SOIL.indexOfFirst { run.local(it) == next }
        if (hole >= 0 && run.holes.containsKey(hole)) { trapCore(player, run, beast, core, hole); return }
        core.walkingQueue.reset()
        core.walkingQueue.addPath(next.x, next.y)
    }

    fun dig(player: Player, soil: Scenery): Boolean {
        val run = current(player)
        if (run == null || run.room != Room.CORE || !run.fighting) { sendMessage(player, "There is no reason to dig here."); return true }
        val i = SOIL.indexOfFirst { run.local(it) == soil.location }
        if (i < 0) return true
        animate(player, 830)
        replace(run, SOIL[i], HOLE)
        run.holes[i] = run.tick + 16
        sendMessage(player, "You dig a hole in the soft soil.")
        return true
    }

    private fun trapCore(player: Player, run: Run, beast: NPC, core: NPC, hole: Int) {
        run.coreTrapped = true
        val tile = run.local(SOIL[hole])
        core.walkingQueue.reset()
        teleport(core, tile)
        animate(core, ANIM_CORE_TRAPPED)
        sendMessage(player, "The dark core gets trapped in the hole!")
        forceWalk(beast, tile.transform(-2, 1, 0), "smart")
        look(player, tile, 600)
        runWorldTask(4) {
            if (current(player) !== run) return@runWorldTask
            face(beast, tile)
            animate(beast, ANIM_BEND)
            val jallek = npc(run, JALLEK_CAVE)
            jallek?.let {
                teleport(it, tile.transform(-4, -3, 0))
                face(it, beast)
                animate(it, 811)
                spawnProjectile(it.location, centre(beast), GFX_JALLEK_SPELL, 40, 60, 0, 50, 15)
            }
            runTask(player, 2) { if (current(player) === run) sendGraphics(Graphics(GFX_JALLEK_HIT), centre(beast)) }
            setAttribute(player, SummersEnd.ATTR_TRAPPED, getAttribute(player, SummersEnd.ATTR_TRAPPED, 0) + 1)
        }
        runWorldTask(8) {
            if (current(player) !== run) return@runWorldTask
            PlayerCamera(player).reset()
            if (core.isActive) core.clear()
            run.core = null
            run.coreTrapped = false
            run.holes.remove(hole)
            replace(run, SOIL[hole], SOFT_SOIL)
            npc(run, JALLEK_CAVE)?.let { teleport(it, run.local(at(2925, 4384))) }
            run.nextAttack = run.tick + 4
            if (getAttribute(player, SummersEnd.ATTR_TRAPPED, 0) >= 3) {
                sendMessage(player, "The Beast seems to have had enough for now and walks deeper into the cave.")
                SummersEnd.setStage(player, SummersEnd.ROOM_GRAVES)
                for (i in run.holes.keys) replace(run, SOIL[i], SOFT_SOIL)
                run.holes.clear()
                retreat(player, run, beast, PASSAGE_2) {
                    spawnBeast(player, run, BEAST_WEAK, Room.GRAVES, run.local(ROOM3_BEAST))
                    setupGraves(player, run)
                }
            }
        }
    }

    // ---- the third room: the graves ----

    private fun setupGraves(player: Player, run: Run) {
        for (i in GRAVES.indices) replace(run, GRAVES[i], GRAVES_BLESS[i])
        if (!run.fighting) return
        val ids = intArrayOf(ERIK_SOUL, JALLEK_SOUL, MERANEK_SOUL)
        for (e in 0..2) {
            run.souls[e]?.let { if (it.isActive) it.clear() }
            val soul = NPC.create(ids[e], run.local(GRAVES[run.soulAt[e]]).transform(0, -1, 0))
            soul.isRespawn = false
            soul.isWalks = false
            soul.isNeverWalks = true
            soul.init()
            run.souls[e] = soul
            sendGraphics(Graphics(GFX_SOUL[e]), run.local(GRAVES[run.soulAt[e]]))
        }
    }

    private fun graveRoom(player: Player, run: Run, beast: NPC) {
        if (run.destroyed) return
        val struck = getAttribute(player, SummersEnd.ATTR_STRUCK, 0)
        val landed = Integer.bitCount(struck)
        // the cursed ground: souls cannot stay in one grave for long
        if (run.tick % 12 == 0 && run.charging < 0) {
            for (e in 0..2) if (RandomFunction.random(10) < 4) {
                val free = GRAVES.indices.filter { g -> run.soulAt.none { it == g } }
                if (free.isEmpty()) continue
                run.soulAt[e] = free[RandomFunction.random(free.size)]
                run.souls[e]?.let { teleport(it, run.local(GRAVES[run.soulAt[e]]).transform(0, -1, 0)) }
                sendGraphics(Graphics(GFX_SOUL[e]), run.local(GRAVES[run.soulAt[e]]))
            }
        }
        if (run.charging >= 0) {
            val g = run.soulAt[run.charging]
            setAttribute(player, ATTR_BLESS_NOW, "${ELDER_NAME[run.charging]}'s grave at ${run.source(run.local(GRAVES[g])).x},${run.source(run.local(GRAVES[g])).y}" +
                if (struck and (1 shl run.charging) != 0) " (already struck: wait behind the Beast)" else "")
            if (run.tick >= run.chargeEnds) release(player, run, beast, run.charging, landed)
            return
        }
        setAttribute(player, ATTR_BLESS_NOW, "wait behind the Beast (east of it) until it charges")
        if (run.tick >= run.nextAttack) {
            run.charging = RandomFunction.random(3)
            run.chargeEnds = run.tick + 5
            animate(beast, ANIM_CHARGE)
            beast.graphics(Graphics(GFX_CHARGE[run.charging]))
        }
    }

    private fun release(player: Player, run: Run, beast: NPC, colour: Int, landed: Int) {
        run.charging = -1
        run.nextAttack = run.tick + Math.max(6, 12 - 2 * landed)
        animate(beast, ANIM_CAST)
        beast.graphics(Graphics(GFX_RELEASE[colour]))
        val from = centre(beast)
        // the Beast faces the passage: whoever is behind it (east) is out of the way
        if (player.location.x > beast.location.x + 4) return
        val target = player.location
        val shots = 3 + landed * 2
        val tiles = (1..shots).map { if (it == 1) target else target.transform(RandomFunction.random(-2, 3), RandomFunction.random(-2, 3), 0) }
        for (t in tiles) spawnProjectile(from, t, GFX_SHOT[colour], 80, 0, 0, 60, 15)
        runTask(player, 3) { if (current(player) === run) for (t in tiles) { sendGraphics(Graphics(GFX_LAND), t); hitIfOn(player, t) } }
    }

    fun bless(player: Player, grave: Scenery): Boolean {
        val run = current(player)
        if (run == null || run.room != Room.GRAVES && run.room != Room.DONE || SummersEnd.stage(player) >= SummersEnd.DESTROYED || run.destroyed) {
            sendMessage(player, "Only corrupted energy rests in this grave - there is nothing for you to bless.")
            return true
        }
        val g = GRAVES.indexOfFirst { run.local(it) == grave.location }
        if (g < 0) return true
        if (player.skills.prayerPoints < 1.0) { sendMessage(player, "You need prayer points to bless the grave."); return true }
        animate(player, 645)
        player.skills.decrementPrayerPoints(5.0)
        val elder = run.soulAt.indexOf(g)
        if (!run.fighting || elder < 0) {
            sendMessage(player, "<col=dd0000>You bless the grave, but it doesn't seem to contain a spirit and the Beast takes the opportunity to drain some of your life points while your soul is exposed.</col>")
            impact(player, RandomFunction.random(30, 61), ImpactHandler.HitsplatType.NORMAL)
            return true
        }
        if (run.charging < 0) { sendMessage(player, "The Beast isn't charging an attack of its own at the moment, so the backlash fails."); return true }
        if (run.charging != elder) { sendMessage(player, "The attack the Beast is currently charging does not match the power you unleashed, so the backlash fails."); return true }
        if (SummersEnd.flag(player, SummersEnd.ATTR_STRUCK, 1 shl elder)) {
            sendMessage(player, "The Beast has already been damaged by ${ELDER_NAME[elder]}'s energy and doesn't seem to take any further harm from it.")
            return true
        }
        SummersEnd.setFlag(player, SummersEnd.ATTR_STRUCK, 1 shl elder)
        val beast = run.beast ?: return true
        run.charging = -1
        run.nextAttack = run.tick + 6
        spawnProjectile(run.local(GRAVES[g]), centre(beast), GFX_SHOT[elder], 0, 80, 0, 50, 15)
        runTask(player, 2) { if (beast.isActive) beast.graphics(Graphics(GFX_RELEASE[elder])) }
        if (Integer.bitCount(getAttribute(player, SummersEnd.ATTR_STRUCK, 0)) < 3) {
            sendMessage(player, "<col=004a00>The backlash succeeds, and ${ELDER_NAME[elder]}'s holy energy damages the Beast.</col>")
            return true
        }
        sendMessage(player, "<col=004a00>The backlash succeeds, and ${ELDER_NAME[elder]}'s holy energy destroys the Beast.</col>")
        destroyBeast(player, run, beast)
        return true
    }

    private fun destroyBeast(player: Player, run: Run, beast: NPC) {
        run.destroyed = true
        run.fighting = false
        removeAttribute(player, ATTR_BLESS_NOW)
        SummersEnd.setStage(player, SummersEnd.DESTROYED)
        lock(player, 6)
        look(player, centre(beast), 500)
        animate(beast, ANIM_DEATH)
        runTask(player, 6) {
            if (current(player) !== run) return@runTask
            PlayerCamera(player).reset()
            if (beast.isActive) beast.clear()
            for (s in run.souls) s?.let { if (it.isActive) it.clear() }
            run.room = Room.DONE
            caveFarewells(player, run)
        }
    }

    /** After the Beast: Summer and the elders in the grave room. */
    private fun caveFarewells(player: Player, run: Run) {
        run.summer = spawn(run, SUMMER_REALM, run.local(at(2982, 4389)), player)
        spawn(run, ERIK_CAVE, run.local(at(2984, 4385)), player)
        spawn(run, JALLEK_CAVE, run.local(at(2986, 4385)), player)
        spawn(run, MERANEK_CAVE, run.local(at(2988, 4385)), player)
    }

    /** "Alright, I'll come with you": out of the cave in the Beast's realm, where the elders give their gifts. */
    fun followElders(player: Player) {
        val run = current(player) ?: return
        fade(player)
        for (npc in run.npcs) if (npc.isActive) npc.clear()
        run.npcs.clear()
        outsideScene(player, run)
        teleport(player, run.local(OUTSIDE_CAVE.transform(0, -1, 0)))
    }

    /** "I'll be there in a minute": the elders go on ahead. */
    fun eldersLeave(player: Player) {
        val run = current(player) ?: return
        for (id in intArrayOf(ERIK_CAVE, JALLEK_CAVE, MERANEK_CAVE)) npc(run, id)?.let { it.clear(); run.npcs.remove(it) }
    }

    private fun outsideScene(player: Player, run: Run) {
        run.room = Room.DONE
        run.summer = spawn(run, SUMMER_REALM, run.local(at(2916, 4331)), player)
        spawn(run, ERIK, run.local(at(2918, 4332)), player)
        spawn(run, JALLEK, run.local(at(2920, 4332)), player)
        spawn(run, MERANEK, run.local(at(2922, 4331)), player)
    }

    /** The elders seal the cave behind them: the mouth swaps back (open in the real world, shut in the realm). */
    fun sealCave(player: Player) {
        val run = current(player)
        if (run != null) getScenery(run.local(CAVE_MOUTH))?.let { animateScenery(it, ANIM_COLLAPSE) }
        setVarbit(player, SummersEnd.VARBIT_CAVE, 0, true)
    }

    /** The end: Summer and the elders fade away and the player is back at the farm in the real world. */
    fun farewell(player: Player) {
        val run = current(player)
        if (run != null) for (npc in run.npcs) if (npc.isActive) sendGraphics(Graphics(GFX_SOUL[0]), npc.location)
        runTask(player, 2) {
            fade(player)
            end(player, REAL_FARM)
        }
    }

    /** The realm's edge, asked about before the player steps out of it. */
    fun askToLeave(player: Player, run: Run) {
        if (run.tick - run.askedAt < 8) return
        if (getAttribute(player, SummersEnd.ATTR_NO_ASK, false)) { leaveToRealWorld(player); return }
        run.askedAt = run.tick
        openDialogue(player, EdgeDialogue())
    }

    // ---- the corpse by the cave's mouth: its tools pass between the two worlds ----

    fun loot(player: Player, corpse: Scenery): Boolean {
        val spirit = current(player)?.borders?.insideBorder(corpse.location) == true
        val side = getAttribute(player, SummersEnd.ATTR_CORPSE, 0)
        if (side != (if (spirit) 1 else 0)) {
            sendMessage(player, "The corpse is not carrying any items that you can loot.")
            return true
        }
        if (freeSlots(player) < 4) {
            sendMessage(player, "You do not have sufficient space in your backpack to carry the items you find on the corpse.")
            return true
        }
        for (id in intArrayOf(Items.BRONZE_PICKAXE_1265, Items.MITHRIL_AXE_1355, Items.SPADE_952, Items.TINDERBOX_590)) addItem(player, id)
        setAttribute(player, SummersEnd.ATTR_CORPSE, 1 - side)
        return true
    }

    // ---- the realm itself ----

    object RealmZone : MapZone("summer's end realm", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.FIRES) {
        override fun death(e: Entity, killer: Entity?): Boolean {
            val player = e as? Player ?: return false
            if (current(player) == null) return false
            end(player, null)
            player.properties.teleportLocation = REAL_FARM
            sendMessage(player, "You wake at the farm. The spirits kept your progress; any logs left on the pits are gone.")
            return true
        }

        override fun move(e: Entity, from: Location, to: Location): Boolean {
            val player = e as? Player ?: return true
            val run = current(player) ?: return true
            val src = run.source(to)
            // the farm's outer edge: going further means going back to the real world
            if (src.y < 4352 && (src.x <= 2883 || src.x >= 3004 || src.y <= 4227)) {
                askToLeave(player, run)
                return false
            }
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            val run = current(player) ?: return true
            if (!logout) runTask(player, 1) { if (current(player) === run && !run.borders.insideBorder(player.location)) end(player, null) }
            return true
        }
    }
}

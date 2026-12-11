package content.quest.anothersliceofham

import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.BEATEN_SIGMUND
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.GUARD
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.HAM_ARCHER
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.HAM_MAGE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.INFILTRATE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.IN_VILLAGE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.MOSSFISTS
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SIGMUND_MAGIC
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SIGMUND_MELEE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SIGMUND_NOPRAYER
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SIGMUND_RANGED
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SIGMUND_SHOWDOWN
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SLIMETOES
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SNIPERS
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.dismiss
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.setStage
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.stage
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.unlockMusic
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.zanik
import core.api.*
import core.game.dialogue.FacialExpression
import core.game.interaction.MovementPulse
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.impl.PulseType
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.path.Pathfinder

/**
 * The quest's private places. The Goblin Village fight is a copy of region 9812 (the cache's village built for this
 * quest, the real village moved by -512, +1920: the tower is at 2440-2447, 5416-5418 on its top floor); H.A.M.'s tunnel
 * and the railway where Zanik is tied are one copy of regions 9558 to 10070, so the guards, sergeants and Sigmund are
 * the player's own. Tiles below are the cache's real tiles, moved into the copy by [at].
 */
object SliceInstances {
    val DIG_ZANIK: Location = Location.create(2512, 5563, 0)
    val VILLAGE: Location = Location.create(2957, 3506, 0)
    val SWAMP_CAVE: Location = Location.create(3170, 9570, 0)

    private const val V_REGION = 9812
    private val V_ORIGIN = Location.create(2432, 5376, 0)
    private val B_ORIGIN = Location.create(2368, 5504, 0)

    class Village(val base: Location) {
        val snipers = ArrayList<NPC>()
        var lastSafe: Location? = null
    }

    class Base(val base: Location) {
        val guards = ArrayList<NPC>()
        var finalGuard: NPC? = null
        val sergeants = ArrayList<NPC>()
        val followingSergeants = HashSet<NPC>()
        var engaged = false
        var passed = false
        var hiding: Location? = null
        var sigmund: NPC? = null
        var tick = 0
    }

    private const val ATTR_VILLAGE = "slice:village"
    private const val ATTR_BASE = "slice:base"

    fun village(p: Player): Village? = getAttribute<Village?>(p, ATTR_VILLAGE, null)
    fun base(p: Player): Base? = getAttribute<Base?>(p, ATTR_BASE, null)

    fun vAt(v: Location, x: Int, y: Int, z: Int = 0): Location = v.transform(x - V_ORIGIN.x, y - V_ORIGIN.y, z)
    fun bAt(b: Location, x: Int, y: Int, z: Int = 0): Location = b.transform(x - B_ORIGIN.x, y - B_ORIGIN.y, z)

    fun inGoblinVillage(p: Player) = village(p) != null || p.location.withinDistance(VILLAGE, 30)
    fun inBase(p: Player) = base(p)?.let { p.location.withinDistance(bAt(it.base, 2405, 5540), 30) } ?: false
    fun inFinalRoom(p: Player) = base(p)?.let { p.location.withinDistance(bAt(it.base, 2543, 5513), 14) } ?: false

    // ---------------------------------------------------------------- spheres and Zanik on the surface

    /** Oldak's second trip: both break their spheres and land in the Goblin Village. */
    fun sphereToVillage(p: Player) {
        val z = zanik(p)
        animate(p, SPHERE_BREAK)
        z?.let { animate(it, SPHERE_BREAK) }
        lock(p, 4)
        runTask(p, 3) {
            teleport(p, VILLAGE)
            z?.properties?.teleportLocation = VILLAGE.transform(1, 0, 0)
            unlockMusic(p, "Slice of Silent Movie")
        }
    }

    /** Called each tick for the player's following Zanik; true when this ended her following. */
    fun followTick(p: Player, z: NPC): Boolean {
        val s = stage(p)
        // Leaving the Goblin Village with her: she goes home by sphere and waits at the railway.
        if (s in IN_VILLAGE..SNIPERS && getAttribute(p, AnotherSliceOfHam.ATTR_SPHERE_TRIP, false) &&
            z.location.withinDistance(VILLAGE, 40) && !p.location.withinDistance(VILLAGE, 40) && village(p) == null &&
            !p.location.withinDistance(z.location, 64)) {
            openDialogue(p, LeaveVillageDialogue(), z)
            return true
        }
        return false
    }

    // ---------------------------------------------------------------- the Goblin Village fight

    /** Into the copy of the village with the snipers on the tower (after the generals' gathering, or coming back). */
    fun enterVillage(p: Player, existing: Location? = null) {
        val base = existing ?: DynamicRegion.create(V_REGION).baseLocation
        val v = Village(base)
        setAttribute(p, ATTR_VILLAGE, v)
        dismiss(p)
        if (existing == null) teleport(p, vAt(base, 2438, 5429))
        swapLadder(v)
        val mage = NPC(HAM_MAGE, vAt(base, 2447, 5417, 2))
        val archer = NPC(HAM_ARCHER, vAt(base, 2445, 5418, 2))
        for (n in listOf(mage, archer)) { n.isRespawn = false; n.isWalks = false; n.init(); v.snipers.add(n) }
        unlockMusic(p, "Ham Attack")
        registerLogoutListener(p, ATTR_VILLAGE) { leaveVillage(it); it.location = VILLAGE }
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (village(p) !== v || !p.isActive) { v.snipers.forEach { if (it.isActive) it.clear() }; return true }
                if (p.location.regionId != base.regionId) { leaveVillage(p); return true }
                if (v.snipers.none { it.isActive && !core.game.node.entity.combat.DeathTask.isDead(it) }) { leaveVillage(p, keepRegion = true); KidnapCutscene(p).start(); return true }
                val local = p.location
                val open = local.z == 0 && local.x >= base.x + 8 && local.x <= base.x + 24 && local.y >= base.y + 43 && local.y <= base.y + 57
                if (open && v.lastSafe != null) {
                    v.snipers.firstOrNull { it.isActive }?.let { spawnProjectile(it.location, local, 10, 40, 0, 0, 40, 15) }
                    sendMessage(p, "An arrow thuds into the ground and forces you to jump back.")
                    p.walkingQueue.reset()
                    p.properties.teleportLocation = v.lastSafe
                } else if (local.z == 0) v.lastSafe = local
                return false
            }
        })
    }

    /** The open middle of the village copy, where the snipers' arrows turn a player back (region-local tiles). */
    fun inOpen(v: Village, l: Location) = l.z == 0 && l.x >= v.base.x + 8 && l.x <= v.base.x + 24 && l.y >= v.base.y + 43 && l.y <= v.base.y + 57

    /**
     * The quest helper's snipers (puzzle slice-snipers): down the west side, clear of the open middle, to the tower's
     * ladder, up it, and each sniper attacked in turn. Null outside the village copy or once both are down.
     */
    fun sniperMove(p: Player): Map<String, Any>? {
        val v = village(p) ?: return null
        val left = v.snipers.filter { it.isActive && !core.game.node.entity.combat.DeathTask.isDead(it) }
        if (left.isEmpty()) return null
        val here = p.location
        fun at(name: String, l: Location) = linkedMapOf<String, Any>("name" to name, "x" to l.x, "y" to l.y, "z" to l.z)
        if (here.z == 2) {
            val n = left.minByOrNull { it.location.getDistance(here) }!!
            return mapOf("action" to mapOf("option" to "Attack"), "target" to at(n.name, n.location))
        }
        val ladder = vAt(v.base, 2442, 5417)
        if (here.getDistance(ladder) <= 1.5) return mapOf("action" to mapOf("option" to "Climb-up"), "target" to at("Ladder", ladder))
        // the tile beside the ladder: the way there from the copy's entry runs down the west strip, clear of the open middle
        return mapOf("action" to mapOf("travel" to true), "target" to at("the tower's ladder", vAt(v.base, 2441, 5417)) + ("exact" to true))
    }

    fun leaveVillage(p: Player, keepRegion: Boolean = false) {
        village(p)?.snipers?.forEach { if (it.isActive) it.clear() }
        removeAttribute(p, ATTR_VILLAGE)
        clearLogoutListener(p, ATTR_VILLAGE)
    }

    /** The tower's foot shows a ladder with no option in the copy; the quest's climbable ladder (23531) stands in its place. */
    private fun swapLadder(v: Village) {
        for (z in 0..1) {
            val old = getScenery(vAt(v.base, 2442, 5417, z)) ?: continue
            if (old.id == LADDER_UP) return
            removeScenery(old)
            addScenery(Scenery(LADDER_UP, old.location, old.type, old.rotation))
            return
        }
        addScenery(LADDER_UP, vAt(v.base, 2442, 5417), 0, 10)
    }

    fun climbTower(p: Player, up: Boolean) {
        val v = village(p) ?: return
        animate(p, if (up) 828 else 827)
        lock(p, 2)
        runTask(p, 1) { teleport(p, if (up) vAt(v.base, 2443, 5417, 2) else vAt(v.base, 2440, 5417, 0)) }
    }

    // ---------------------------------------------------------------- H.A.M.'s tunnel

    /** Down the new ladder in the swamp caves. At stage 9 the guards are back; at 10 the way is clear. */
    fun enterBase(p: Player) {
        val b = Base(DynamicRegion.create(9558, 10070).baseLocation)
        setAttribute(p, ATTR_BASE, b)
        registerLogoutListener(p, ATTR_BASE) { leaveBase(it); it.location = SWAMP_CAVE }
        teleport(p, bAt(b.base, 2397, 5556))
        unlockMusic(p, "Ham and Seek")
        if (stage(p) >= BEATEN_SIGMUND) return
        for ((i, id) in listOf(MOSSFISTS, SLIMETOES).withIndex()) {
            val n = NPC(id, bAt(b.base, 2396 + i * 2, 5555))
            n.isRespawn = false; n.isWalks = false; n.init()
            b.sergeants.add(n); b.followingSergeants.add(n)
        }
        // once the teleport has landed: started in the same tick, the scene took the swamp cave the player was leaving
        // as its region and its exit, and its end put him back there
        runWorldTask(2) { if (base(p) === b) BaseArrivalCutscene(p).start() }
    }

    /** After the arrival scene: the patrol comes back with the final guard, and the stealth begins. */
    fun startPatrol(p: Player) {
        val b = base(p) ?: return
        for (i in 0..2) {
            val g = NPC(GUARD, bAt(b.base, 2410 + i, 5529))
            g.isRespawn = false; g.isWalks = false; g.isAggressive = false; g.init()
            b.guards.add(g)
        }
        val f = NPC(GUARD, bAt(b.base, 2412, 5529))
        f.isRespawn = false; f.isWalks = false; f.isAggressive = false; f.init()
        face(f, bAt(b.base, 2412, 5540))
        b.finalGuard = f
        // up the hall and the west corridor to the arrival room's door, in single file: the corridor is two tiles wide,
        // and walked three abreast to points on wall tiles (2404,5533) the patrol stuck and never passed
        val route = listOf(bAt(b.base, 2408, 5536), bAt(b.base, 2400, 5537), bAt(b.base, 2397, 5544), bAt(b.base, 2397, 5551))
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (base(p) !== b || !p.isActive) { clearBase(b); return true }
                b.tick++
                followSergeants(p, b)
                if (inFinalRoom(p)) return false
                // The patrol waits a while, then walks the corridor north and round the corner.
                if (!b.passed && b.tick > 16) {
                    b.guards.forEachIndexed { i, g ->
                        val leg = ((b.tick - 16 - 2 * i) / 8).coerceIn(0, route.size - 1)
                        if (b.tick - 16 >= 2 * i && !g.walkingQueue.hasPath() && g.location != route[leg]) forceWalk(g, route[leg], "smart")
                    }
                    if (b.guards.all { it.location.withinDistance(route.last(), 2) }) {
                        b.passed = true
                        b.guards.forEach { it.clear() }
                    }
                }
                if (b.hiding != null && p.location != b.hiding) b.hiding = null
                if (!b.passed && b.tick > 16 && b.guards.any { sees(it, p, if (b.hiding != null) 2 else 4) }) {
                    b.guards.firstOrNull()?.let { sendChat(it, "You there!") }
                    caught(p); return true
                }
                // The guard at the ladder: a following sergeant draws him off, otherwise he sees the player.
                val fg = b.finalGuard
                if (fg != null && fg.isActive && !b.engaged) {
                    val sarge = b.followingSergeants.firstOrNull { it.isActive && it.location.withinDistance(fg.location, 8) }
                    if (sarge != null && p.location.withinDistance(fg.location, 7)) engage(b, fg, sarge)
                    else if (sees(fg, p, 5)) { sendChat(fg, "Intruder!"); caught(p); return true }
                }
                if (b.engaged && b.tick % 6 == 0) b.sergeants.firstOrNull { fighting(it) }?.let {
                    sendChat(it, listOf("Quick! Me keep human busy!", "Ha ha ha!", "Take that!").random())
                }
                return false
            }
        })
    }

    private fun sees(g: NPC, p: Player, range: Int) = g.isActive && g.location.z == p.location.z && g.location.withinDistance(p.location, range)

    private fun engage(b: Base, guard: NPC, sarge: NPC) {
        b.engaged = true
        b.followingSergeants.remove(sarge)
        sarge.pulseManager.clear(PulseType.STANDARD)
        sendChat(guard, "Goblin!")
        runTask(guard, 2) { sendChat(guard, "Kill it!") }
        guard.isWalks = true
        guard.attack(sarge)
        sarge.attack(guard)
        setAttribute(sarge, "slice:fighting", true)
    }

    fun fighting(npc: NPC) = getAttribute(npc, "slice:fighting", false)

    fun sergeantCount(p: Player) = base(p)?.sergeants?.count { it.isActive && !fighting(it) } ?: 0

    /** Both follow (2), one waits (1: [which] stays), both wait (0). */
    fun orderSergeants(p: Player, follow: Int, which: NPC? = null) {
        val b = base(p) ?: return
        val free = b.sergeants.filter { it.isActive && !fighting(it) }
        b.followingSergeants.clear()
        when (follow) {
            2 -> b.followingSergeants.addAll(free)
            1 -> b.followingSergeants.addAll(free.filter { it !== which }.take(1))
        }
        free.filter { it !in b.followingSergeants }.forEach { it.pulseManager.clear(PulseType.STANDARD); it.walkingQueue.reset() }
    }

    fun orderOne(p: Player, npc: NPC, follow: Boolean) {
        val b = base(p) ?: return
        if (follow) b.followingSergeants.add(npc) else { b.followingSergeants.remove(npc); npc.pulseManager.clear(PulseType.STANDARD); npc.walkingQueue.reset() }
    }

    private fun followSergeants(p: Player, b: Base) {
        for (n in b.followingSergeants) {
            if (!n.isActive || n.location.z != p.location.z) continue
            if (!n.location.withinDistance(p.location, 1) && !n.pulseManager.hasPulseRunning())
                n.pulseManager.run(object : MovementPulse(n, p, Pathfinder.SMART) {
                    override fun pulse(): Boolean { n.face(p); return true }
                }, PulseType.STANDARD)
        }
    }

    /** The arrival room's north end: seven tiles from where the patrol stops, out of its sight (four). */
    private val HOLD = Location.create(2397, 5558, 0)
    /** Six tiles north of the ladder's guard: inside his engage range (seven, a sergeant beside within eight), outside his sight (five). */
    private val STAGING = Location.create(2411, 5535, 0)
    private val LADDER_DOWN = Location.create(2413, 5526, 0)

    /**
     * The quest helper's tunnel (puzzle slice-tunnel): wait out of sight until the patrol has walked past, then to a
     * tile near the ladder's guard with a sergeant following, who draws him off, then down the ladder. Both sergeants
     * follow from the arrival; told to wait, the free one is asked to follow again. Null outside the tunnel.
     */
    /**
     * The quest helper's showdown (puzzle sigmund): Sigmund prays against every style, and only the ancient mace's
     * special takes his prayer away. The mace wielded, its special switched on while he still prays, then attack him.
     * Null with no Sigmund about.
     */
    fun sigmundMove(p: Player): Map<String, Any>? {
        val sigmund = RegionManager.getLocalNPCs(p.location, 20).firstOrNull { it.isActive && it.id in intArrayOf(SIGMUND_SHOWDOWN, SIGMUND_MELEE, SIGMUND_RANGED, SIGMUND_MAGIC, SIGMUND_NOPRAYER) }
            ?: return null
        val praying = sigmund.id != SIGMUND_NOPRAYER
        if (praying && !inEquipment(p, AnotherSliceOfHam.MACE) && inInventory(p, AnotherSliceOfHam.MACE))
            return mapOf("action" to mapOf("option" to "Wield", "item" to "Ancient mace"), "target" to mapOf("name" to "Ancient mace"))
        if (praying && inEquipment(p, AnotherSliceOfHam.MACE) && !p.settings.isSpecialToggled)
            return mapOf("action" to mapOf("special" to true), "target" to mapOf("name" to sigmund.name))
        return mapOf("action" to mapOf("option" to "Attack"), "target" to mapOf("name" to sigmund.name, "x" to sigmund.location.x, "y" to sigmund.location.y, "z" to sigmund.location.z))
    }

    fun tunnelMove(p: Player): Map<String, Any>? {
        val b = base(p) ?: return null
        if (inFinalRoom(p)) return null
        val here = p.location
        fun tile(l: Location) = linkedMapOf<String, Any>("name" to "Tunnel", "x" to l.x, "y" to l.y, "z" to l.z, "exact" to true)
        fun go(l: Location) = if (here == l) mapOf("action" to mapOf("wait" to true), "target" to tile(l)) else mapOf("action" to mapOf("travel" to true), "target" to tile(l))
        if (!b.passed) return go(bAt(b.base, HOLD.x, HOLD.y))
        val fg = b.finalGuard
        if (b.engaged || fg == null || !fg.isActive) {
            val l = bAt(b.base, LADDER_DOWN.x, LADDER_DOWN.y)
            return mapOf("action" to mapOf("option" to "Climb-down"), "target" to linkedMapOf<String, Any>("name" to "Ladder", "x" to l.x, "y" to l.y, "z" to l.z))
        }
        if (b.followingSergeants.none { it.isActive && !fighting(it) }) {
            val n = b.sergeants.firstOrNull { it.isActive && !fighting(it) } ?: return go(bAt(b.base, STAGING.x, STAGING.y))
            return mapOf("action" to mapOf("option" to "Talk-to"), "dialogue" to listOf("Both of you follow me", "Follow me"),
                "target" to linkedMapOf<String, Any>("name" to n.name, "x" to n.location.x, "y" to n.location.y, "z" to n.location.z))
        }
        return go(bAt(b.base, STAGING.x, STAGING.y))
    }

    /** Hide-behind on a crate: the guards walking past see a hidden player only from two squares. */
    fun hide(p: Player, crate: Scenery) {
        val b = base(p) ?: return
        animate(p, CROUCH)
        b.hiding = p.location
        sendMessage(p, "You hide behind the crate.")
    }

    private fun caught(p: Player) {
        sendMessage(p, "You are caught and thrown out of the tunnel.")
        leaveBase(p)
        AnotherSliceOfHam.fadeTeleport(p, SWAMP_CAVE)
    }

    fun leaveBase(p: Player) {
        base(p)?.let { clearBase(it) }
        removeAttribute(p, ATTR_BASE)
        clearLogoutListener(p, ATTR_BASE)
    }

    private fun clearBase(b: Base) {
        (b.guards + b.sergeants + listOfNotNull(b.finalGuard, b.sigmund)).forEach { if (it.isActive) it.clear() }
    }

    /** Down the ladder at the tunnel's end to the railway where Zanik is tied. */
    fun toRailway(p: Player) {
        val b = base(p) ?: return
        animate(p, 827)
        lock(p, 2)
        runTask(p, 1) {
            teleport(p, bAt(b.base, 2544, 5510))
            unlockMusic(p, "Slice of Station")
            if (stage(p) == INFILTRATE && b.sigmund == null) runTask(p, 1) { ShowdownCutscene(p).start() }
        }
    }

    fun backUp(p: Player, toTunnel: Boolean) {
        val b = base(p)
        animate(p, 828)
        lock(p, 2)
        runTask(p, 1) {
            if (toTunnel && b != null) teleport(p, bAt(b.base, 2413, 5527))
            else { leaveBase(p); teleport(p, Location.create(3171, 9569, 0)) }
        }
    }

    /** The fight starts once the showdown scene ends. */
    fun spawnSigmund(p: Player) {
        val b = base(p) ?: return
        val s = NPC(SIGMUND_SHOWDOWN, bAt(b.base, 2546, 5512))
        s.isRespawn = false; s.isWalks = true; s.init()
        b.sigmund = s
        setAttribute(s, "slice:owner", p)
        unlockMusic(p, "Ham Attack")
        s.attack(p)
    }

    fun sigmundAlive(p: Player) = base(p)?.sigmund?.let { it.isActive && !core.game.node.entity.combat.DeathTask.isDead(it) } ?: false

    const val LADDER_UP = 23531
    const val SPHERE_BREAK = 6107     // guessed: the cache's sphere-smash sequence was not found by name
    const val CROUCH = 2111           // guessed: a crouching sequence of the 2008 block
}

/** Zanik turns back when the player leaves the Goblin Village with her. */
class LeaveVillageDialogue : core.game.dialogue.DialogueLabeller() {
    override fun addConversation() {
        npc(FacialExpression.OLD_NORMAL, AnotherSliceOfHam.ZANIK, "Where are we going?")
        npc(FacialExpression.OLD_NORMAL, AnotherSliceOfHam.ZANIK, "I'll meet you back in Dorgesh-Kaan, ${AnotherSliceOfHam.name(player!!)}.")
        exec { player, _ -> dismiss(player) }
    }
}

/** Sigmund on the tracks: he prays against whatever hits him until the ancient mace's special takes his prayer away. */
class SigmundBehavior : NPCBehavior(SIGMUND_SHOWDOWN, SIGMUND_MELEE, SIGMUND_RANGED, SIGMUND_MAGIC, SIGMUND_NOPRAYER) {
    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        val player = attacker as? Player ?: return
        if (self.id == SIGMUND_NOPRAYER) return
        if (getAttribute(self, "ancient-mace-special", -10) >= GameWorld.ticks - 3) {
            self.transform(SIGMUND_NOPRAYER)
            sendNPCDialogue(player, SIGMUND_NOPRAYER, "What's happening? That weapon is overcoming Saradomin's protection! You've taken away the last of my prayer energy!", FacialExpression.ANGRY)
            return
        }
        val (form, line) = when (state.style) {
            CombatStyle.RANGE -> SIGMUND_RANGED to "Saradomin protect me from missiles!"
            CombatStyle.MAGIC -> SIGMUND_MAGIC to "Saradomin protect me from magic"
            else -> SIGMUND_MELEE to "Saradomin protect me from melee!"
        }
        if (self.id != form) { self.transform(form); sendChat(self, line) }
        state.neutralizeHits()
    }

    override fun onDeathStarted(self: NPC, killer: Entity) {
        val p = getAttribute<Player?>(self, "slice:owner", null) ?: (killer as? Player) ?: return
        setStage(p, BEATEN_SIGMUND)
        openDialogue(p, SigmundBeatenDialogue(), self)
    }
}

class SigmundBeatenDialogue : core.game.dialogue.DialogueLabeller() {
    override fun addConversation() {
        npc(FacialExpression.ANGRY, SIGMUND_NOPRAYER, "Bah! You win again, ${AnotherSliceOfHam.name(player!!)}! But someday, somehow, I will have my revenge!")
        npc(FacialExpression.OLD_NORMAL, AnotherSliceOfHam.ZANIK, "Quick, ${AnotherSliceOfHam.name(player!!)}! Untie me before the train comes!")
    }
}

/** The H.A.M. snipers fight only from their tower: melee cannot reach them past the crates. */
class HamSniperBehavior : NPCBehavior(HAM_ARCHER, HAM_MAGE) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (style == CombatStyle.MELEE) {
            if (shouldSendMessage && attacker is Player) sendMessage(attacker, "You can't reach them from here.")
            return false
        }
        return true
    }
}

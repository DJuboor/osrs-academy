package content.quest.deathtothedorgeshuun

import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.STOREROOM
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_CORPSE
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_GUARD_DEAD
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_GUARD_WARNED
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_TRAPDOOR
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.ZANIK_DEAD
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.stage
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.vb
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.setVb
import core.api.*
import core.game.dialogue.FacialExpression
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.tools.Log
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation

/**
 * The H.A.M. store rooms, sneaked through with Zanik (stage 5), in a copy of the rooms for each player so the guards
 * Zanik shoots are that player's alone. The order is the quest helper's: walk behind the first guard and talk to him so
 * he turns his back on Zanik; through the crack, round to the second guard and talk to him; tell Zanik "Now!" while
 * the guard patrolling the corridor walks away from her; leave Zanik waiting at the end of the corridor and show
 * yourself at the far end of the east corridor so the fourth guard walks past her; leave her waiting north of the
 * corridor and come at the last guard from the west. A guard who sees you in his corridor otherwise catches you.
 * The answers are registered for the agents (the tiles in [SAFE]) and in the quest guide's steps.
 */
object DttdStoreroom {
    const val REGION = 10321
    private const val ATTR = "dttd:store"
    private const val LOGOUT_KEY = "dttd-store"
    val GUARDS = intArrayOf(4301, 4302, 4303, 4304, 4305)
    const val GUARD_DOOR = 4306
    val HIDEOUT_TRAPDOOR: Location = Location.create(3166, 9623, 0)
    val JAIL: Location = Location.create(3185, 9610, 0)

    // the rooms as the quest helper places them (global tiles of region 10321)
    val ENTRY: Location = Location.create(2568, 5185, 0) // academy: beside the ladder up (2567,5185); the quest helper's 2567,5186 is wall in the 2009 map
    val G1: Location = Location.create(2570, 5189, 0)
    val BEHIND_G1: Location = Location.create(2569, 5189, 0)
    val G2: Location = Location.create(2566, 5192, 0)
    val BEHIND_G2: Location = Location.create(2566, 5193, 0)
    val PATROL_WEST: Location = Location.create(2567, 5195, 0)
    val PATROL_EAST: Location = Location.create(2575, 5195, 0)
    val G4: Location = Location.create(2577, 5198, 0)
    val G4_LURE: Location = Location.create(2577, 5191, 0)
    val G5: Location = Location.create(2572, 5202, 0)
    val G5_LURE: Location = Location.create(2566, 5201, 0)
    val DOOR: Location = Location.create(2571, 5204, 0)

    /** The tiles an agent stands on to work through the rooms, in order (quest helper's own points). */
    val SAFE: List<Location> = listOf(ENTRY, BEHIND_G1, Location.create(2569, 5195, 0), Location.create(2566, 5195, 0), BEHIND_G2,
        Location.create(2576, 5195, 0), G4_LURE, Location.create(2577, 5200, 0), G5_LURE, DOOR.transform(0, -1, 0))

    class State(val base: Location) {
        val guards = arrayOfNulls<NPC>(5)
        var patrolEast = true
        var lure4 = false
        var lure5 = false
    }

    fun state(player: Player): State? = getAttribute<State?>(player, ATTR, null)
    fun inside(player: Player): Boolean { val s = state(player) ?: return false; return player.location.regionId == s.base.regionId }
    fun local(s: State, global: Location): Location = s.base.transform(global.x - 2560, global.y - 5184, global.z)
    fun global(s: State, l: Location): Location = Location.create(l.x - s.base.x + 2560, l.y - s.base.y + 5184, l.z)
    private fun dead(player: Player, i: Int) = vb(player, VB_GUARD_DEAD[i]) == 1

    fun enter(player: Player) {
        val region = DynamicRegion.create(REGION)
        val s = State(region.baseLocation)
        // the map has plain Large doors (13094, 13096, "Open") at the meeting room; the quest's are the Listen-at pair
        for (i in 0..1) getScenery(local(s, DOOR.transform(i, 0, 0)))?.let { SceneryBuilder.replace(it, it.transform(DttdListeners.DOORS[i])) }
        setAttribute(player, ATTR, s)
        registerMapZone(StoreroomZone(), getRegionBorders(region.id))
        registerLogoutListener(player, LOGOUT_KEY) { p -> p.location = HIDEOUT_TRAPDOOR; cleanup(p) }
        val starts = arrayOf(G1, G2, PATROL_WEST, G4, G5)
        val faces = arrayOf(Direction.EAST, Direction.SOUTH, Direction.EAST, Direction.SOUTH, Direction.EAST)
        for (i in 0..4) {
            if (dead(player, i)) continue
            val g = NPC(GUARDS[i], local(s, starts[i]))
            g.isWalks = false
            g.isRespawn = false
            g.init()
            g.faceLocation(g.location.transform(faces[i], 1))
            s.guards[i] = g
        }
        teleport(player, local(s, ENTRY))
        DttdZanik.summon(player, DttdZanik.FOLLOWER_HAM, local(s, ENTRY).transform(1, 0, 0))
        GameWorld.Pulser.submit(object : Pulse(2) {
            override fun pulse(): Boolean {
                if (state(player) !== s || !player.isActive) return true
                patrol(player, s)
                return false
            }
        })
        runTask(player, 2) { DttdZanik.open(player, "store_start") }
    }

    fun cleanup(player: Player) {
        val s = state(player) ?: return
        s.guards.forEach { it?.clear() }
        removeAttribute(player, ATTR)
        clearLogoutListener(player, LOGOUT_KEY)
    }

    /** The guard in the corridor walks its length and back. */
    private fun patrol(player: Player, s: State) {
        val g = s.guards[2] ?: return
        if (!g.isActive) return
        val target = local(s, if (s.patrolEast) PATROL_EAST else PATROL_WEST)
        if (g.location == target) s.patrolEast = !s.patrolEast
        val next = local(s, if (s.patrolEast) PATROL_EAST else PATROL_WEST)
        val step = g.location.transform(Integer.signum(next.x - g.location.x), 0, 0)
        g.walkingQueue.reset()
        g.walkingQueue.addPath(step.x, step.y)
        g.faceLocation(step.transform(Integer.signum(next.x - g.location.x), 0, 0))
        // a patrolling guard who walks into you catches you
        if (inside(player) && player.location.y == g.location.y && player.location.withinDistance(g.location, 2) &&
            Integer.signum(player.location.x - g.location.x) == (if (s.patrolEast) 1 else -1)) {
            sendChat(g, "What are you doing here!?")
            caught(player)
        }
    }

    /** Walking about the rooms (StoreroomZone): the lures and the guards who see you. */
    fun step(player: Player) {
        val s = state(player) ?: return
        if (stage(player) != STOREROOM || player.locks.isMovementLocked) return
        val at = global(s, player.location)
        val zanik = DttdZanik.current(player)
        val zanikAt = zanik?.let { global(s, it.location) }
        // guard 1: seen coming at him, he warns you off; walking round behind him, he turns and Zanik shoots
        if (!dead(player, 0)) {
            if (at == BEHIND_G1) return kill(player, 0, "Hey! Where do you think you're going?", "Uh!", "first")
            if (at.withinDistance(G1, 2) && vb(player, VB_GUARD_WARNED[0]) == 0) {
                setVb(player, VB_GUARD_WARNED[0], 1)
                return openDialogue(player, StoreTalk(player.username, "g1_warn"), s.guards[0] ?: return)
            }
            return
        }
        // guard 4: shown yourself at the bottom of the east corridor with Zanik waiting at its end
        if (dead(player, 2) && !dead(player, 3)) {
            val g = s.guards[3] ?: return
            trace(player, "step at=$at zanik=$zanikAt waiting=${zanik?.waiting} lure4=${s.lure4} guard=${global(s, g.location)} active=${g.isActive}")
            if (at.x == G4.x && at.y in G4_LURE.y..G4.y - 1) {
                val zanikReady = zanik?.waiting == true && zanikAt != null && zanikAt.y == 5195 && zanikAt.x in 2575..2576
                trace(player, "in the lure lane: zanikReady=$zanikReady")
                if (!zanikReady) { sendChat(g, "You there! You aren't allowed in here!"); return caught(player) }
                if (!s.lure4) {
                    s.lure4 = true
                    sendChat(g, "You there! You aren't allowed in here!")
                    forceWalk(g, player.location, "smart")
                    GameWorld.Pulser.submit(object : Pulse(1) {
                        override fun pulse(): Boolean {
                            if (state(player) !== s || !g.isActive) { trace(player, "lure pulse ends: state=${state(player) === s} active=${g.isActive}"); return true }
                            trace(player, "lure pulse: guard=${global(s, g.location)} moving=${g.walkingQueue.isMoving}")
                            if (global(s, g.location).y <= 5195) { kill(player, 3, null, null, "fourth"); return true }
                            return false
                        }
                    })
                }
            }
            return
        }
        // guard 5: from the west end of his corridor with Zanik waiting at the east end
        if (dead(player, 3) && !dead(player, 4)) {
            val g = s.guards[4] ?: return
            if (at.y in 5201..5203) {
                val zanikReady = zanik?.waiting == true && zanikAt != null && zanikAt.x == 2577 && zanikAt.y in 5199..5200
                if (!zanikReady || at.x > 2568) { sendChat(g, "Hey! You there!"); return caught(player) }
                if (!s.lure5) {
                    s.lure5 = true
                    g.faceLocation(player.location)
                    forceWalk(g, player.location, "smart")
                    runTask(player, 2) { if (state(player) === s) kill(player, 4, "Hey! You there!", null, "last") }
                }
            }
        }
    }

    /**
     * An agent's next move for guard 4 or 5 (the quest helper's points), as the copy's tiles: Zanik called back if she
     * waits anywhere else, the player to her spot, "Wait here." once she stands on it, then the walk round to the lure
     * tile (for guard 5 by the central corridor, since the north corridor's east end is in his sight). Null for the rest.
     */
    fun lureMove(player: Player): Map<String, Any>? {
        val s = state(player) ?: return null
        val zanik = DttdZanik.current(player) ?: return null
        val at = global(s, player.location)
        val zAt = global(s, zanik.location)
        val spot: Location; val inPlace: Boolean; val lure: Location
        when {
            dead(player, 2) && !dead(player, 3) -> { spot = Location.create(2576, 5195, 0); inPlace = zAt.y == 5195 && zAt.x in 2575..2576; lure = G4_LURE }
            dead(player, 3) && !dead(player, 4) -> { spot = Location.create(2577, 5200, 0); inPlace = zAt.x == 2577 && zAt.y in 5199..5200; lure = if (at.x > 2568) Location.create(2566, 5195, 0) else G5_LURE }
            else -> return null
        }
        if (dead(player, 2) && !dead(player, 3)) trace(player, "move at=$at zanik=$zAt waiting=${zanik.waiting} inPlace=$inPlace lure4=${s.lure4}")
        fun tile(g: Location) = local(s, g).let { mapOf("name" to "Store room", "x" to it.x, "y" to it.y, "z" to it.z, "exact" to true) }
        fun talk(option: String) = mapOf("action" to mapOf("option" to "Talk-to"), "dialogue" to listOf(option),
            "target" to mapOf("name" to "Zanik", "x" to zanik.location.x, "y" to zanik.location.y, "z" to zanik.location.z))
        return when {
            zanik.waiting && inPlace -> mapOf("action" to mapOf("travel" to true), "target" to tile(lure))
            zanik.waiting -> talk("Follow me!")
            inPlace -> talk("Wait here.")
            at != spot -> mapOf("action" to mapOf("travel" to true), "target" to tile(spot))
            else -> mapOf("action" to mapOf("wait" to true), "target" to tile(at)) // she has a tick to catch up
        }
    }

    /** A call trace for the fourth guard's lure: which of the move or the lure stalls. */
    private fun trace(player: Player, line: String) = log(DttdStoreroom::class.java, Log.WARN, "dttd-trace ${player.username} t=${GameWorld.ticks} $line")

    /** Talk-to on a store room guard. */
    fun talk(player: Player, npc: NPC) {
        val s = state(player)
        val i = GUARDS.indexOf(npc.id)
        if (s == null || stage(player) != STOREROOM || i < 0) return sendMessage(player, "Nothing interesting happens.")
        val at = global(s, player.location)
        when {
            i == 2 -> sendMessage(player, "Nothing interesting happens.")
            i == 0 && at == BEHIND_G1 -> kill(player, 0, "Hey! Where do you think you're going?", "Uh!", "first")
            i == 1 && dead(player, 0) && at == BEHIND_G2 -> kill(player, 1, "Hey! What are you--", "Unk!", "second")
            else -> openDialogue(player, DttdTalk(player.username, "store_guard"), npc)
        }
    }

    /** Zanik shoots guard [i] in the back. */
    fun kill(player: Player, i: Int, line1: String?, line2: String?, after: String) {
        val s = state(player) ?: return
        val g = s.guards[i] ?: return
        val zanik = DttdZanik.current(player)
        lock(player, 3)
        g.walkingQueue.reset()
        g.faceLocation(player.location)
        if (line1 != null) sendChat(g, line1)
        if (zanik != null) { zanik.faceLocation(g.location); spawnProjectile(zanik, g, BOLT) }
        runTask(player, 2) {
            if (line2 != null) sendChat(g, line2)
            animate(g, Animation(DEATH_ANIM))
            setVb(player, VB_GUARD_DEAD[i], 1)
            s.guards[i] = null
            runTask(g, 3) { g.clear() }
            openDialogue(player, StoreTalk(player.username, after), zanik ?: g)
        }
    }

    /** The "Now!" to Zanik: true when the patrolling guard had his back to her. */
    fun shootPatrol(player: Player): Boolean {
        val s = state(player) ?: return false
        val g = s.guards[2] ?: return true
        val zanik = DttdZanik.current(player) ?: return false
        val away = Integer.signum(g.location.x - zanik.location.x) == (if (s.patrolEast) 1 else -1)
        if (!away) return false
        spawnProjectile(zanik, g, BOLT)
        animate(g, Animation(DEATH_ANIM))
        setVb(player, VB_GUARD_DEAD[2], 1)
        s.guards[2] = null
        runTask(g, 3) { g.clear() }
        return true
    }

    fun nearEastGuard(player: Player): Boolean { val s = state(player) ?: return false; return global(s, player.location).x >= 2575 }

    fun zanikLabel(player: Player): String = when {
        !dead(player, 0) -> if (vb(player, VB_GUARD_WARNED[0]) == 1) "store_spotted" else "store_start"
        !dead(player, 1) -> "store_g2"
        !dead(player, 2) -> "store_g3"
        !dead(player, 3) -> "store_g4"
        !dead(player, 4) -> "store_g5"
        else -> "store_door"
    }

    /** Caught: the guards knock you out, and Zanik, who slipped away, lets you out to try again. */
    fun caught(player: Player) {
        val s = state(player) ?: return
        lock(player, 4)
        s.lure4 = false
        s.lure5 = false
        DttdZanik.setWaiting(player, false)
        player.walkingQueue.reset()
        runTask(player, 2) {
            teleport(player, local(s, ENTRY))
            DttdZanik.current(player)?.let { it.properties.teleportLocation = local(s, ENTRY).transform(1, 0, 0) }
            // the guards go back to their posts
            for (i in 0..4) s.guards[i]?.let { if (i != 2) { it.walkingQueue.reset(); it.properties.teleportLocation = local(s, arrayOf(G1, G2, PATROL_WEST, G4, G5)[i]) } }
            runTask(player, 1) { DttdZanik.open(player, "caught") }
        }
    }

    /** Listen-at on the meeting room's doors. */
    fun listen(player: Player) {
        if (stage(player) != STOREROOM || state(player) == null) return sendMessage(player, "You listen at the door but hear nothing.")
        if ((0..4).any { !dead(player, it) }) return sendMessage(player, "You'd better deal with the guards before you try that.")
        openDialogue(player, StoreTalk(player.username, "listen"), DttdZanik.current(player) ?: return)
    }

    /** "Got you, you spy!": the guards take Zanik outside and throw you in the cell. */
    fun seized(player: Player) {
        val s = state(player)
        if (s != null) {
            val g = NPC(GUARD_DOOR, player.location.transform(0, -1, 0))
            g.isWalks = false
            g.isRespawn = false
            g.init()
            g.faceLocation(player.location)
            sendChat(g, "Got you, you spy!")
            runTask(g, 4) { g.clear() }
        }
        lock(player, 6)
        DeathToTheDorgeshuun.setStage(player, ZANIK_DEAD)
        setVb(player, VB_CORPSE, 1)
        setVb(player, VB_TRAPDOOR, 3)
        runTask(player, 3) {
            DttdZanik.leave(player, toCellar = false)
            cleanup(player)
            teleport(player, JAIL)
            runTask(player, 2) { openDialogue(player, StoreTalk(player.username, "awake"), NPC(Z, player.location)) }
        }
    }

    const val BOLT = 27
    const val DEATH_ANIM = 836
}

/** The store rooms' scripted lines (transcript, "HAM & Seek" and "A rude awakening"). */
class StoreTalk(val n: String, val start: String) : core.game.dialogue.DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, start) }
        label("g1_warn")
            npc(FacialExpression.ANGRY, GUARD_TALK, "Hey! Ordinary members aren't allowed here!")
            npc(FacialExpression.ANGRY, GUARD_TALK, "Go back upstairs and I'll say nothing about it. But if any of the other guards see you you're in big trouble!")
            npc(FacialExpression.OLD_SNEAKY, Z, "*whispers* Get him to face away from me...")
        label("first")
            npc(FacialExpression.OLD_NORMAL, Z, "We can get through this if we work together, $n. But I can't get too close to the guards or they'll see I'm not human.")
            npc(FacialExpression.OLD_NORMAL, Z, "You've got to get them to turn their backs on me so I can shoot them without them seeing me draw my crossbow.")
        label("second")
            npc(FacialExpression.OLD_HAPPY, Z, "Thanks, $n!")
            npc(FacialExpression.OLD_NORMAL, Z, "Is the coast clear to get past?")
            exec { player, npc -> DttdZanik.open(player, "store_g3", npc) }
        label("fourth")
            npc(FacialExpression.OLD_HAPPY, Z, "Another one down!")
            exec { player, _ -> DttdZanik.setWaiting(player, false) }
        label("last")
            npc(FacialExpression.OLD_HAPPY, Z, "That's the last of them! Now to listen to what's happening in the meeting room!")
            exec { player, _ -> DttdZanik.setWaiting(player, false) }
        label("listen")
            line("You listen at the door...")
            player("I can't hear anything.")
            npc(FacialExpression.OLD_NORMAL, Z, "Shh! I can hear them.")
            line("Zanik listens...")
            npc(FacialExpression.OLD_NORMAL, Z, "They're saying something about... they're planning something... something about a machine...")
            npc(FacialExpression.OLD_DISTRESSED, Z, "Oh! Oh no!")
            player(FacialExpression.ASKING, "What are they saying?")
            npc(FacialExpression.OLD_DISTRESSED, Z, "We've got to do something, $n! They're going to--")
            exec { player, _ -> DttdStoreroom.seized(player) }
        label("awake")
            player(FacialExpression.SAD, "Oww... my head...")
            player(FacialExpression.WORRIED, "Zanik?")
            player(FacialExpression.PANICKED, "Where's Zanik?")
    }
}

class StoreroomZone : MapZone("H.A.M. store rooms", true, ZoneRestriction.CANNON, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.FOLLOWERS) {
    override fun locationUpdate(e: Entity, last: Location?) { // null for an NPC on its first step (Zanik summoned in)
        if (e is Player) DttdStoreroom.step(e)
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player && !logout) DttdStoreroom.cleanup(e)
        return super.leave(e, logout)
    }

    override fun death(e: Entity, killer: Entity?): Boolean {
        if (e !is Player) return false
        e.properties.teleportLocation = DttdStoreroom.HIDEOUT_TRAPDOOR
        return true
    }
}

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
import org.rs09.consts.Components
import org.rs09.consts.Sounds
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation

/**
 * The H.A.M. store rooms, sneaked through with Zanik (stage 5), in a copy of the rooms for each player so the guards
 * Zanik shoots are that player's alone.
 *
 * What each guard does is from the 2009 and 2010 RuneScape Wiki guides, today's OSRS and RS3 wikis with the RS3 wiki's map
 * of the guards, the OSRS transcript and the quest helper's tiles:
 *  1. stands south, warns you off, then keeps facing you: walk past him and he turns his back on Zanik;
 *  2. looks south down the west corridor: come round behind him by the crack in the wall and talk to him;
 *  3. walks the central corridor from end to end, and sees along it the way he walks: "Now!" while his back is to Zanik;
 *  4. looks south down the east corridor and comes after you: he walks past Zanik, waiting where the central one ends;
 *  5. guards the double doors and never leaves them: he turns to you, and his back to Zanik at the corridor's other end.
 * One who sees you with Zanik in no place to shoot him has you jailed upstairs, and all five are at their posts again.
 * No source gives the patrol's pause, how far a guard sees or the beat of a shot: the first two are set here ([PAUSE],
 * [PATROL_SIGHT] and the tiles in [spotter]), the last is read off the animation (the string is let go 65 cycles into [DRAW_ANIM]).
 */
object DttdStoreroom {
    const val REGION = 10321
    private const val ATTR = "dttd:store"
    private const val LOGOUT_KEY = "dttd-store"
    val GUARDS = intArrayOf(4301, 4302, 4303, 4304, 4305)
    const val GUARD_DOOR = 4306
    val HIDEOUT_TRAPDOOR: Location = Location.create(3166, 9623, 0)
    val JAIL: Location = Location.create(3185, 9610, 0)
    val JAIL_DOOR: Location = Location.create(3183, 9611, 0)
    val OUTSIDE_JAIL: Location = Location.create(3182, 9611, 0)

    // the rooms as the quest helper places them (global tiles of region 10321)
    val ENTRY: Location = Location.create(2568, 5185, 0) // academy: beside the ladder up (2567,5185); the quest helper's 2567,5186 is wall in the 2009 map
    val G1: Location = Location.create(2570, 5189, 0)
    private val G1_WARNS: Location = Location.create(2572, 5188, 0)
    val BEHIND_G1: Location = Location.create(2569, 5189, 0)
    val G2: Location = Location.create(2566, 5192, 0)
    val BEHIND_G2: Location = Location.create(2566, 5193, 0)
    val PATROL_WEST: Location = Location.create(2567, 5195, 0)
    val PATROL_EAST: Location = Location.create(2576, 5195, 0)
    val G4: Location = Location.create(2577, 5198, 0)
    val G4_LURE: Location = Location.create(2577, 5191, 0)
    val G5: Location = Location.create(2572, 5202, 0)
    private val G5_ZANIK: Location = Location.create(2577, 5200, 0)
    val G5_LURE: Location = Location.create(2566, 5201, 0)
    val DOOR: Location = Location.create(2571, 5204, 0)
    private val POSTS = arrayOf(G1, G2, PATROL_WEST, G4, G5)
    private val FACES = arrayOf(Direction.EAST, Direction.SOUTH, Direction.EAST, Direction.SOUTH, Direction.SOUTH)

    // where Zanik keeps out of a guard's sight, and where she steps out to shoot him
    private val HIDE_G1: Location = Location.create(2573, 5188, 0)
    private val SHOOT_G1: Location = Location.create(2573, 5189, 0)
    private val HIDE_G2: Location = Location.create(2568, 5189, 0)
    private val SHOOT_G2: Location = Location.create(2566, 5189, 0)
    private val SHOOT_G3: Location = Location.create(2566, 5195, 0)
    val SHOOT_G4: Location = Location.create(2576, 5195, 0)
    private val SHOOT_G5_EAST: Location = Location.create(2577, 5201, 0)
    private val SHOOT_G5_WEST: Location = Location.create(2566, 5201, 0)

    /** Ticks the patrolling guard stands at each end before he turns. */
    const val PAUSE = 2
    /** Tiles the patrolling guard sees ahead of him: time enough, walking, from the crack to the west corridor behind his back. */
    const val PATROL_SIGHT = 6
    /** The last tile, walking east, from which he leaves time to read the helper, click and be gone. */
    private const val GO_UNTIL = 2570

    class State(val base: Location) {
        val guards = arrayOfNulls<NPC>(5)
        /** The way the patrolling guard walks and looks. */
        var patrolEast = true
        var pause = 0
        /** The fourth guard is after you. */
        var lured = false
        /** Zanik is about to shoot the patrolling guard. */
        var aimed = false
        /** A shot or a capture is playing out: nobody else sees you until it is over. */
        var busy = false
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
        for (i in 0..4) {
            if (dead(player, i)) continue
            val g = NPC.create(GUARDS[i], local(s, POSTS[i]), FACES[i])
            g.isWalks = false
            g.isRespawn = false
            g.init()
            g.faceLocation(g.location.transform(FACES[i], 1))
            s.guards[i] = g
        }
        teleport(player, local(s, ENTRY))
        DttdZanik.summon(player, DttdZanik.FOLLOWER_HAM, local(s, ENTRY).transform(1, 0, 0))
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (state(player) !== s || !player.isActive) return true
                if (inside(player)) tick(player, s) // not yet on the tick he climbs down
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

    /** One tick of the rooms: the patrol, where Zanik keeps, and who sees you. */
    private fun tick(player: Player, s: State) {
        patrol(s)
        val zanik = DttdZanik.current(player)
        zanik?.post = if (s.busy) null else post(player, s)?.let { local(s, it) }
        if (s.busy || stage(player) != STOREROOM) return
        val at = global(s, player.location)
        s.guards[0]?.let { g ->
            if (vb(player, VB_GUARD_WARNED[0]) == 1 && at.withinDistance(G1, 8)) g.face(player)
            // past him, he has turned his back on Zanik
            if (at.x < G1.x && at.y in 5188..5189) return shoot(player, s, 0, SHOOT_G1, "Hey! Where do you think you're going?", "Uh!", "first")
            if (at.y >= 5187 && at.withinDistance(G1, 3) && vb(player, VB_GUARD_WARNED[0]) == 0) {
                setVb(player, VB_GUARD_WARNED[0], 1)
                player.walkingQueue.reset()
                g.face(player)
                return openDialogue(player, StoreTalk(player.username, "g1_warn"), g)
            }
        }
        if (s.lured) return chase(player, s, at)
        val i = spotter(s, at)
        if (i < 0) return
        val zanikAt = zanik?.let { global(s, it.location) }
        when {
            i == 3 && dead(player, 2) && zanikAt != null && zanikAt.y == 5195 && zanikAt.x >= 2574 -> {
                setVb(player, VB_GUARD_WARNED[3], 1)
                s.lured = true
                zanik.waiting = true // she stays at the corridor's end, whether she was told to or was at your heels
                if (zanikAt != SHOOT_G4) forceWalk(zanik, local(s, SHOOT_G4), "smart")
                val g = s.guards[3]!!
                sendChat(g, SPOTTED[3])
                g.face(player)
                walk(g, local(s, G4_LURE))
            }
            i == 4 && zanikAt != null && zanikAt.x == 2577 && zanikAt.y in 5198..5200 && at.x < G5.x -> lastGuard(player, s, SHOOT_G5_EAST)
            i == 4 && zanikAt != null && zanikAt.x == 2566 && zanikAt.y in 5198..5200 && at.x > G5.x -> lastGuard(player, s, SHOOT_G5_WEST)
            else -> caught(player, s, i)
        }
    }

    private fun lastGuard(player: Player, s: State, from: Location) {
        setVb(player, VB_GUARD_WARNED[4], 1)
        shoot(player, s, 4, from, SPOTTED[4], null, "last")
    }

    /** The guard who sees you at [at] (a tile of the map's own rooms), or -1. Each looks along the corridor he faces. */
    fun spotter(s: State, at: Location): Int {
        val patrol = s.guards[2]
        return when {
            s.guards[1] != null && at.x == G2.x && at.y in 5189 until G2.y -> 1
            patrol != null && at.y == PATROL_WEST.y && (at.x - global(s, patrol.location).x).let { if (s.patrolEast) it in 0..PATROL_SIGHT else it in -PATROL_SIGHT..0 } -> 2
            s.guards[3] != null && at.x == G4.x && at.y in 5190 until G4.y -> 3
            s.guards[4] != null && at.y in 5201..5203 -> 4
            else -> -1
        }
    }

    /** Where Zanik waits by herself: she "can't get too close to the guards or they'll see I'm not human". Null: at your side. */
    private fun post(player: Player, s: State): Location? {
        val y = global(s, player.location).y
        return when {
            s.guards[0] != null -> if (y >= 5188) HIDE_G1 else null
            s.guards[1] != null -> if (y >= 5190) HIDE_G2 else null
            else -> null
        }
    }

    /** The guard in the corridor walks its length and back, a tile a tick, and stands a moment at each end. */
    private fun patrol(s: State) {
        val g = s.guards[2] ?: return
        if (!g.isActive || g.getAttribute("dttd:held", false)) return
        val end = local(s, if (s.patrolEast) PATROL_EAST else PATROL_WEST)
        if (g.location != end) {
            if (!g.walkingQueue.hasPath()) walk(g, end)
            return
        }
        if (s.aimed || s.pause++ < PAUSE) return // while Zanik takes aim at him he does not turn
        s.pause = 0
        s.patrolEast = !s.patrolEast
        walk(g, local(s, if (s.patrolEast) PATROL_EAST else PATROL_WEST))
    }

    private fun walk(g: NPC, to: Location) {
        g.walkingQueue.reset()
        g.walkingQueue.addPath(to.x, to.y)
    }

    /** The fourth guard comes down the east corridor after you; with his back to Zanik, he is hers. */
    private fun chase(player: Player, s: State, at: Location) {
        val g = s.guards[3] ?: return
        val from = global(s, g.location)
        when {
            from.y < SHOOT_G4.y -> shoot(player, s, 3, SHOOT_G4, null, null, "fourth")
            // he has you before he is past her: you stood still, or went back to her side
            at.withinDistance(from, 1) || (at.x < G4.x && at.y == SHOOT_G4.y && from.y <= SHOOT_G4.y + 1) -> caught(player, s, 3)
            !g.walkingQueue.hasPath() -> walk(g, local(s, G4_LURE))
        }
    }

    /**
     * The quest helper's next move against the guards, as this copy's tiles: which guard, where to stand, and for the one
     * who walks the corridor, when to go and when to wait. It is read every second while the helper is open. Null once
     * all five are down (and outside the rooms).
     */
    fun guideMove(player: Player): Map<String, Any>? {
        val s = state(player) ?: return null
        if (!inside(player)) return null
        val zanik = DttdZanik.current(player) ?: return null
        val at = global(s, player.location)
        val zAt = global(s, zanik.location)
        val i = (0..4).firstOrNull { !dead(player, it) } ?: return null
        fun target(name: String, kind: String, l: Location) = mapOf("kind" to kind, "name" to name, "x" to l.x, "y" to l.y, "z" to l.z)
        fun go(text: String, to: Location) = mapOf("text" to text, "action" to mapOf("travel" to true), "target" to target("Store room", "tile", local(s, to)) + ("exact" to true))
        fun guard(i: Int) = target("Guard", "npc", s.guards[i]!!.location)
        fun hold(text: String, on: Map<String, Any?> = target("Store room", "tile", player.location)) = mapOf("text" to text, "action" to mapOf("wait" to true), "target" to on)
        fun talk(text: String, option: String) = mapOf("text" to text, "action" to mapOf("option" to "Talk-to"), "dialogue" to listOf(option), "target" to target("Zanik", "npc", zanik.location))
        fun squeeze(text: String, y: Int) = mapOf("text" to text, "action" to mapOf("option" to "Squeeze-through"), "target" to target("Crack", "object", local(s, Location.create(2569, y, 0))))
        // he has his back to the west, and time enough left to walk before he turns
        val backTurned = s.patrolEast && s.guards[2]?.let { global(s, it.location).x <= GO_UNTIL } == true
        if (s.busy || s.guards[i] == null) return hold("Guard ${i + 1} of 5: watch.")
        return when (i) {
            0 -> if (vb(player, VB_GUARD_WARNED[0]) == 0) go("Guard 1 of 5 stands where the passage from the ladder meets the south corridor, looking east at you. Walk up to him: he only warns you. Zanik hangs back by herself.", G1_WARNS)
                else go("Guard 1 of 5: now walk round him to the marked tile behind him. He turns to keep facing you, and Zanik shoots him in the back.", BEHIND_G1)
            1 -> when {
                at.y <= 5189 -> squeeze("Guard 2 of 5 looks south down the west corridor, so don't walk into it. Squeeze through the crack in the wall here; Zanik stays behind.", 5190)
                at.y in 5190..5194 && at.x == 2569 ->
                    if (at.y < 5194) go("Guard 2 of 5: go up to the second crack, but don't squeeze through yet.", Location.create(2569, 5194, 0))
                    else if (backTurned) squeeze("GO NOW: guard 3 is walking east, his back to you. Squeeze through the second crack, then straight on west and round the corner (left) without stopping.", 5194)
                    else hold("WAIT here. Guard 3 walks the corridor beyond this crack. Go when he sets off east (right) from its west end.", guard(2))
                else -> mapOf("text" to "Guard 2 of 5: go west and round the corner to the tile north of him, behind his back, and talk to him. He turns to you, and Zanik shoots him from the south.",
                    "action" to mapOf("option" to "Talk-to"), "target" to guard(1))
            }
            2 -> when {
                at.y == PATROL_WEST.y && at.x > 2566 -> go("Guard 3 of 5: get out of his corridor, to the tile round the corner.", BEHIND_G2)
                backTurned -> talk("NOW: guard 3 is walking east, his back to you both. Tell Zanik \"Now!\"", "Now!")
                else -> hold("WAIT: guard 3 would see Zanik. Talk to her and leave the options open; pick \"Now!\" when he has turned at the west end and walks away east.", guard(2))
            }
            3 -> {
                val inPlace = zAt.y == SHOOT_G4.y && zAt.x in 2575..2576
                when {
                    s.lured -> go("Guard 4 of 5 is coming after you: keep walking south. Zanik shoots him when he has passed her.", G4_LURE)
                    inPlace && zanik.waiting -> go("Guard 4 of 5 looks south down the east corridor. Walk round the corner past Zanik and straight on south. Don't stop: he follows you past her.", G4_LURE)
                    zanik.waiting -> talk("Guard 4 of 5: Zanik waits in the wrong place. Tell her \"Follow me!\"", "Follow me!")
                    inPlace -> talk("Guard 4 of 5: tell Zanik \"Wait here.\" at this end of the corridor.", "Wait here.")
                    at != SHOOT_G4 -> go("Guard 4 of 5: take Zanik to the east end of the middle corridor. Stop on the marked tile: round the corner he sees you.", SHOOT_G4)
                    else -> hold("Guard 4 of 5: let Zanik catch up with you.") // she has a tick to
                }
            }
            else -> {
                val inPlace = zAt.x == 2577 && zAt.y in 5199..5200
                when {
                    inPlace && zanik.waiting && at.x > 2568 -> go("Guard 5 of 5: leave her there and go back down and west along the middle corridor. Keep out of the north corridor on this side.", Location.create(2566, 5195, 0))
                    inPlace && zanik.waiting -> go("Guard 5 of 5: walk north into the west end of the north corridor. He turns on you, and Zanik shoots him from the east end.", G5_LURE)
                    zanik.waiting -> talk("Guard 5 of 5: Zanik waits in the wrong place. Tell her \"Follow me!\"", "Follow me!")
                    inPlace -> talk("Guard 5 of 5: tell Zanik \"Wait here.\" just short of the north corridor.", "Wait here.")
                    at != G5_ZANIK -> go("Guard 5 of 5 stands before the double doors and sees the whole north corridor. Take Zanik up the east corridor to the marked tile, two short of the top.", G5_ZANIK)
                    else -> hold("Guard 5 of 5: let Zanik catch up with you.")
                }
            }
        }
    }

    /** Talk-to on a store room guard. */
    fun talk(player: Player, npc: NPC) {
        val s = state(player)
        val i = GUARDS.indexOf(npc.id)
        if (s == null || stage(player) != STOREROOM || i < 0) return sendMessage(player, "Nothing interesting happens.")
        if (s.busy) return
        val at = global(s, player.location)
        when {
            i == 2 -> sendMessage(player, "Nothing interesting happens.")
            i == 1 && at.y > G2.y -> {
                setVb(player, VB_GUARD_WARNED[1], 1)
                shoot(player, s, 1, SHOOT_G2, "Hey! What are you--", "Unk!", "second")
            }
            else -> openDialogue(player, DttdTalk(player.username, "store_guard"), npc)
        }
    }

    /**
     * Zanik shoots guard [i] in the back from [from]: he says [line1] to your face, she steps out, draws and fires, he falls
     * with [line2], and the talk goes on at [after].
     */
    private fun shoot(player: Player, s: State, i: Int, from: Location, line1: String?, line2: String?, after: String) {
        val g = s.guards[i] ?: return
        val zanik = DttdZanik.current(player) ?: return caught(player, s, i)
        s.busy = true
        s.lured = false
        s.aimed = i == 2
        player.walkingQueue.reset()
        player.pulseManager.clear()
        closeDialogue(player)
        player.lock(40)
        if (i != 2) g.face(player)
        zanik.scripted = true
        val spot = local(s, from)
        if (zanik.location != spot) forceWalk(zanik, spot, "smart")
        if (line1 != null) player.dialogueInterpreter.sendDialogues(g.id, FacialExpression.ANGRY, true, *splitLines(line1))
        GameWorld.Pulser.submit(object : Pulse(1) {
            var waited = 0
            var drawn = 0
            override fun pulse(): Boolean {
                if (state(player) !== s || !player.isActive) return true
                if (drawn == 0) {
                    if (zanik.location != spot) {
                        if (!zanik.walkingQueue.hasPath()) forceWalk(zanik, spot, "smart")
                        if (++waited == 10) zanik.properties.teleportLocation = spot // she was left waiting rooms away
                        return false
                    }
                    if (waited++ < 1 && i != 3) return false // he has had time to turn and speak
                    drawn = 1
                    draw(zanik, g)
                    if (i == 3) walk(g, local(s, G4.transform(0, maxOf(global(s, player.location).y + 1, G4_LURE.y) - G4.y, 0))) // on down the corridor, short of you
                    return false
                }
                when (drawn++) {
                    HIT -> {
                        g.walkingQueue.reset()
                        animate(g, Animation(DEATH_ANIM))
                        playGlobalAudio(g.location, Sounds.HUMAN_DEATH_512)
                        setVb(player, VB_GUARD_DEAD[i], 1)
                        s.guards[i] = null
                        if (line2 != null) player.dialogueInterpreter.sendDialogues(g.id, FacialExpression.SAD, true, line2)
                    }
                    HIT + 3 -> {
                        g.clear()
                        s.busy = false
                        zanik.face(null)
                        zanik.scripted = false
                        zanik.waiting = false
                        player.unlock()
                        openDialogue(player, StoreTalk(player.username, after), zanik)
                        return true
                    }
                }
                return false
            }
        })
    }

    /** Zanik draws her bone crossbow and fires: the crossbow in her hands is the graphic's, she carries none to be seen. */
    private fun draw(zanik: NPC, target: NPC) {
        zanik.walkingQueue.reset()
        zanik.face(target)
        visualize(zanik, DRAW_ANIM, DRAW_GFX)
        bolt(zanik, target, DRAW_RELEASE)
    }

    /** Her bolt and its sound, let go [release] client cycles into the animation played with it. */
    fun bolt(zanik: NPC, target: NPC, release: Int): Int {
        val flight = 5 * zanik.location.getDistance(target.location).toInt()
        core.game.node.entity.impl.Projectile.create(zanik, target, BOLT, 25, 30, release, release + 5 + flight).send()
        playGlobalAudio(zanik.location, Sounds.DTTD_BONE_CROSSBOW_1081, release)
        return release + 5 + flight
    }

    /** "Now!": Zanik steps into the corridor and shoots if the patrolling guard has his back to her. */
    fun now(player: Player) {
        val s = state(player) ?: return
        if (s.busy || s.guards[2] == null) return
        if (s.patrolEast) return shoot(player, s, 2, SHOOT_G3, null, null, "third")
        caught(player, s, 2, "Noo! He's seen us!")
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

    /** Caught by guard [i]: he points you out, you are knocked out, and you wake in the hideout's cell. [zanikSays]: her line, when it was her shot. */
    private fun caught(player: Player, s: State, i: Int, zanikSays: String? = null) {
        val g = s.guards[i]
        s.busy = true
        s.lured = false
        player.walkingQueue.reset()
        player.pulseManager.clear()
        closeDialogue(player)
        player.lock(20)
        DttdZanik.current(player)?.scripted = true // she keeps back: the cell is where she is next seen
        if (g != null) {
            g.setAttribute("dttd:held", true)
            g.walkingQueue.reset()
            g.face(player)
            animate(g, Animation(POINT_ANIM))
            // the patrolling guard's words are in the chat box, the others' over their heads
            if (zanikSays == null && i == 2) player.dialogueInterpreter.sendDialogues(g.id, FacialExpression.ANGRY, true, SPOTTED[2])
            else if (zanikSays == null) sendChat(g, SPOTTED[i])
        }
        if (zanikSays != null) player.dialogueInterpreter.sendDialogues(Z, FacialExpression.OLD_DISTRESSED, true, zanikSays)
        var t = 0
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (!player.isActive || (t < BLACK && state(player) !== s)) return true
                when (++t) {
                    3 -> openOverlay(player, Components.FADE_TO_BLACK_120)
                    BLACK -> jail(player)
                    BLACK + 1 -> { closeOverlay(player); openOverlay(player, Components.FADE_FROM_BLACK_170) }
                    BLACK + 3 -> {
                        player.unlock()
                        DttdZanik.open(player, "caught")
                        letOut(player)
                        return true
                    }
                }
                return false
            }
        })
    }

    private fun jail(player: Player) {
        closeDialogue(player)
        // every guard is back at his post, and has forgotten you
        for (v in VB_GUARD_DEAD) setVb(player, v, 0)
        for (v in VB_GUARD_WARNED) if (v != 0) setVb(player, v, 0)
        cleanup(player)
        teleport(player, JAIL)
        DttdZanik.summon(player, DttdZanik.FOLLOWER_HAM, OUTSIDE_JAIL).waiting = true
    }

    /** Once she has said so (or been cut short), Zanik opens the cell and you walk out. */
    private fun letOut(player: Player) {
        val zanik = DttdZanik.current(player) ?: return
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (!player.isActive || DttdZanik.current(player) !== zanik) return true
                if (player.dialogueInterpreter.dialogue != null) return false
                val inside = player.location.x in 3183..3188 && player.location.y in 9607..9612 && player.location.z == 0
                if (!inside) { zanik.waiting = false; return true } // he picked the lock himself
                zanik.faceLocation(JAIL_DOOR)
                animate(zanik, Animation(OPEN_CELL_ANIM))
                player.locks.lockInteractions(12)
                var t = 0
                GameWorld.Pulser.submit(object : Pulse(1) {
                    override fun pulse(): Boolean {
                        if (!player.isActive) return true
                        if (player.location != JAIL_DOOR && ++t < 10) {
                            if (!player.walkingQueue.hasPath()) forceWalk(player, JAIL_DOOR, "smart")
                            return false
                        }
                        player.locks.unlockInteraction()
                        zanik.waiting = false
                        if (player.location == JAIL_DOOR) handleAutowalkDoor(player, getScenery(JAIL_DOOR))
                        return true
                    }
                })
                return true
            }
        })
    }

    /** Listen-at on the meeting room's doors. */
    fun listen(player: Player) {
        if (stage(player) != STOREROOM || state(player) == null) return sendMessage(player, "You listen at the door but hear nothing.")
        if ((0..4).any { !dead(player, it) }) return sendMessage(player, "You'd better deal with the guards before you try that.")
        val s = state(player)!!
        val zanik = DttdZanik.current(player) ?: return
        val here = global(s, player.location)
        // the two of them at the two doors
        val beside = local(s, Location.create(if (here.x <= DOOR.x) DOOR.x + 1 else DOOR.x, DOOR.y - 1, 0))
        zanik.waiting = true
        if (zanik.location != beside) forceWalk(zanik, beside, "smart")
        player.faceLocation(player.location.transform(0, 1, 0))
        openDialogue(player, StoreTalk(player.username, "listen"), zanik)
    }

    /** Bends [e] to the door ([start], [ticks] long) and holds them there ([idle]) until [rise]. */
    fun bend(player: Player, e: Entity, start: Int, idle: Int, ticks: Int) {
        val s = state(player) ?: return
        e.faceLocation(e.location.transform(0, 1, 0))
        animate(e, Animation(start))
        setAttribute(e, "dttd:bent", idle)
        GameWorld.Pulser.submit(object : Pulse(ticks) {
            override fun pulse(): Boolean {
                if (state(player) !== s || !e.isActive || getAttribute(e, "dttd:bent", 0) != idle) return true
                if (e === player && player.dialogueInterpreter.dialogue == null) { rise(e, LISTEN_UP); return true } // walked off
                animate(e, Animation(idle))
                setDelay(5) // the idle's 160 cycles
                return false
            }
        })
    }

    fun rise(e: Entity, anim: Int) {
        if (getAttribute(e, "dttd:bent", 0) == 0) return
        removeAttribute(e, "dttd:bent")
        animate(e, Animation(anim), true)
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
            animate(g, Animation(POINT_ANIM))
            s.busy = true
            player.dialogueInterpreter.sendDialogues(g.id, FacialExpression.ANGRY, true, "Got you, you spy!")
            runTask(g, 8) { g.clear() }
        }
        removeAttribute(player, "dttd:bent")
        lock(player, 10)
        DeathToTheDorgeshuun.setStage(player, ZANIK_DEAD)
        setVb(player, VB_CORPSE, 1)
        setVb(player, VB_TRAPDOOR, 3)
        runTask(player, 2) {
            openOverlay(player, Components.FADE_TO_BLACK_120)
            runTask(player, BLACK - 3) {
                closeDialogue(player)
                DttdZanik.leave(player, toCellar = false)
                cleanup(player)
                teleport(player, JAIL)
                runTask(player, 1) {
                    closeOverlay(player)
                    openOverlay(player, Components.FADE_FROM_BLACK_170)
                    runTask(player, 2) { openDialogue(player, StoreTalk(player.username, "awake"), NPC(Z, player.location)) }
                }
            }
        }
    }

    // Jagex's own names for these, from OSRS's cache, which holds them under the same ids as this one
    const val DRAW_ANIM = 4206 // dttd_zanik_draw_and_fire_crossbow
    const val DRAW_GFX = 694 // dttd_zaniks_crossbow_drawn_and_fired
    const val DRAW_RELEASE = 65 // the cycle its string springs back
    const val BOLT = 696 // dttd_bone_crossbowbolt_travel
    const val DEATH_ANIM = 4200 // dttd_ham_cut_scene_death
    const val POINT_ANIM = 4207 // dttd_ham_guard_pointing
    const val OPEN_CELL_ANIM = 5997 // dttd_zanik_open_cell
    const val LISTEN_DOWN = 4195 // dttd_bend_to_listen_at_door
    const val LISTEN = 4196 // dttd_bent_to_listen_at_door_idle
    const val LISTEN_UP = 4197 // dttd_standing_after_listen_at_door
    const val ZANIK_LISTEN_DOWN = 4201 // dttd_zanik_bend_to_listen_at_door
    const val ZANIK_LISTEN = 4202
    const val ZANIK_LISTEN_UP = 4203
    /** Ticks from the draw to the bolt in his back. */
    private const val HIT = 3
    /** Ticks from being seen to a black screen. */
    private const val BLACK = 7
    private val SPOTTED = arrayOf("", "Hey! What are you doing here? Get out!", "What are you doing here!?", "You there! You aren't allowed in here!", "Hey! You there!")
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
        label("third")
            npc(FacialExpression.OLD_HAPPY, Z, "We got him, $n!")
        label("fourth")
            npc(FacialExpression.OLD_HAPPY, Z, "Another one down!")
        label("last")
            npc(FacialExpression.OLD_HAPPY, Z, "That's the last of them! Now to listen to what's happening in the meeting room!")
        label("listen")
            exec { player, _ -> DttdStoreroom.bend(player, player, DttdStoreroom.LISTEN_DOWN, DttdStoreroom.LISTEN, 6) }
            line("You listen at the door...")
            exec { player, _ -> DttdStoreroom.rise(player, DttdStoreroom.LISTEN_UP) }
            player("I can't hear anything.")
            npc(FacialExpression.OLD_NORMAL, Z, "Shh! I can hear them.")
            exec { player, npc -> DttdStoreroom.bend(player, npc, DttdStoreroom.ZANIK_LISTEN_DOWN, DttdStoreroom.ZANIK_LISTEN, 2) }
            line("Zanik listens...")
            npc(FacialExpression.OLD_NORMAL, Z, "They're saying something about... they're planning something... something about a machine...")
            exec { _, npc -> DttdStoreroom.rise(npc, DttdStoreroom.ZANIK_LISTEN_UP) }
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

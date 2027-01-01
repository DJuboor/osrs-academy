package content.quest.icthlarinslittlehelper

import content.data.Quests
import core.api.*
import core.api.utils.PlayerCamera
import core.game.node.entity.Entity
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.music.MusicZone
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.ForceMoveCtx
import core.game.world.update.flag.context.Graphics
import core.net.packet.PacketRepository
import core.net.packet.context.MinimapStateContext
import core.net.packet.out.MinimapState
import core.tools.RandomFunction
import org.rs09.consts.Components
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion as I

/*
 * Klenter's Pyramid. As in the live game every visit, in the present or in a memory, has the pyramid to itself: a
 * private copy of region 13199. Every tile in the quest's code is the real pyramid's, translated through
 * [PyramidMemory.real] and [PyramidMemory.inst].
 */

/** The quest's own sound effects, by the names they carry in the cache of the time. */
object IcthlarinSounds {
    const val SPECTRE_APPEAR = 1162
    const val HAPPY_MEOW = 1163
    const val HYPNOTISE = 1164
    const val SPECTRE_ATTACK = 1165
    const val SPECTRE_DEATH = 1166
    const val SPECTRE_HIT = 1167
    const val SPECTRE_REMOVE = 1168
    const val MEOW = 1169
    const val PIT_FALL = 1171
    const val PIT_JUMP = 1172
    const val PIT_JUMP_FALL = 1173
    const val PIT_LAND = 1174
    const val PIT_SHOOT = 1175
    const val SAD_MEOW = 1176
    const val TILE_MOVE = 1178
    const val TILE_RESET = 1179
    const val WALL_CRUSHED = 1181
    const val SCARABS_APPEAR = 1478
    const val QUICK_TELEPORT = 198
    const val SCRAPE = 2410
    const val UNLOCK = 2419
    const val PICK_UP = 2582
    const val PUT_DOWN = 2739
}

/**
 * A scene that runs by the clock: the player is held, each step comes some ticks after the one before, and nothing of
 * it is left to happen once the player has died, logged out or been taken elsewhere.
 */
class Steps private constructor(val player: Player) {
    private val live get() = player.isActive && getAttribute<Any?>(player, ATTR, null) === this && !DeathTask.isDead(player)

    fun after(ticks: Int, step: () -> Unit) { runWorldTask(ticks) { if (live) step() } }

    fun done() {
        if (getAttribute<Any?>(player, ATTR, null) !== this) return
        removeAttribute(player, ATTR)
        player.unlock()
    }

    companion object {
        private const val ATTR = "icthlarin:steps"
        fun running(player: Player) = getAttribute<Any?>(player, ATTR, null) != null

        /** Null while another scene has the player. */
        fun begin(player: Player): Steps? {
            if (running(player) || DeathTask.isDead(player)) return null
            val steps = Steps(player)
            setAttribute(player, ATTR, steps)
            player.walkingQueue.reset()
            player.lock()
            return steps
        }

        fun interrupt(player: Player) {
            if (!running(player)) return
            removeAttribute(player, ATTR)
            player.unlock()
            Screen.reset(player)
        }
    }
}

/** What the screen does in the quest's scenes: the fades, a flashback's trance, the minimap, the camera. */
object Screen {
    const val TO_BLACK = Components.FADE_TO_BLACK_120
    const val FROM_BLACK = Components.FADE_FROM_BLACK_170
    /** What a flashback is seen through: the dark that stirs round the edges of the view, the quest's own interface. */
    const val TRANCE = 146

    fun toBlack(player: Player) { closeOverlay(player); openOverlay(player, TO_BLACK) }
    fun fromBlack(player: Player) {
        closeOverlay(player)
        openOverlay(player, FROM_BLACK)
        runWorldTask(7) { if (player.isActive && player.interfaceManager.overlay?.id == FROM_BLACK) closeOverlay(player) }
    }
    fun trance(player: Player) { closeOverlay(player); openOverlay(player, TRANCE) }
    fun minimap(player: Player, shown: Boolean) =
        PacketRepository.send(MinimapState::class.java, MinimapStateContext(player, if (shown) 0 else 2))

    /** A scene's message, which goes by itself: there is no "click here to continue". */
    fun box(player: Player, text: String) { player.dialogueInterpreter.sendPlainMessage(true, text) }

    fun reset(player: Player) {
        if (!player.isActive) return
        minimap(player, true)
        PlayerCamera(player).reset()
        if (player.interfaceManager.overlay?.id.let { it == TO_BLACK || it == FROM_BLACK || it == TRANCE }) closeOverlay(player)
    }
}

/** A player's own pyramid, and what of it is a memory. */
object PyramidMemory {
    const val REGION = 13199
    const val BASE_X = 3264
    const val BASE_Y = 9152
    /** Hypnotized plays while hypnotised, Mirage on the later visits. */
    private const val HYPNOTIZED = 384
    private const val MIRAGE = 388
    private const val ATTR_VISIT = "icthlarin:visit"
    /** The present's item (the jar, or the holy symbol) whose place the unholy symbol has in a memory. */
    private const val ATTR_PRESENT = "/save:icthlarin:present"
    /** Saved for as long as a visit lasts: a copy of the pyramid is gone when the server comes back from a crash. */
    private const val ATTR_INSIDE = "/save:icthlarin:inside"
    private const val LOGOUT = "icthlarin-memory"
    private val MUMMIES = arrayOf(
        intArrayOf(2015, 3279, 9176), intArrayOf(2016, 3277, 9186), intArrayOf(2017, 3310, 9171),
        intArrayOf(2018, 3284, 9189), intArrayOf(2019, 3306, 9183))

    class Visit(val region: DynamicRegion, val base: Location) {
        var flashback = false
        val npcs = ArrayList<NPC>()
        /** The jar's guardian or the Possessed Priest. */
        var foe: NPC? = null
        var swarmed = false
        fun clear() {
            npcs.forEach { if (it.isActive) it.clear() }
            npcs.clear()
            foe?.let { if (it.isActive) it.clear() }
            foe = null
        }
    }

    private fun held(player: Player): Visit? = getAttribute<Visit?>(player, ATTR_VISIT, null)
    fun visit(player: Player): Visit? {
        val v = held(player) ?: return null
        val l = player.location
        return if (l.x in v.base.x until v.base.x + 64 && l.y in v.base.y until v.base.y + 64) v else null
    }
    fun inPyramid(player: Player) = visit(player) != null
    /** In a flashback (and not merely in the pyramid). */
    fun inMemory(player: Player) = visit(player)?.flashback == true

    fun real(player: Player, loc: Location): Location =
        visit(player)?.let { Location.create(loc.x - it.base.x + BASE_X, loc.y - it.base.y + BASE_Y, loc.z) } ?: loc
    private fun place(v: Visit, real: Location): Location = Location.create(real.x - BASE_X + v.base.x, real.y - BASE_Y + v.base.y, real.z)
    fun inst(player: Player, real: Location): Location = visit(player)?.let { place(it, real) } ?: real

    /** Into the pyramid (or on to another tile of the one the player is in), its creatures back in their places. */
    fun enter(player: Player, at: Location, flashback: Boolean): Visit {
        val v = visit(player) ?: run {
            cleanup(player)
            val region = DynamicRegion.create(REGION)
            for (z in 0 until 4) region.assembleNpcList(z).forEach { it.clear() } // the copy's people are what the stage calls for
            PyramidZone.INSTANCE.register(getRegionBorders(region.id))
            Visit(region, region.baseLocation).also {
                setAttribute(player, ATTR_VISIT, it)
                setAttribute(player, ATTR_INSIDE, true)
                player.properties.isSafeZone = true
                player.properties.safeRespawn = IcthlarinListeners.OUTSIDE_PYRAMID
                registerLogoutListener(player, LOGOUT) { p -> p.location = IcthlarinListeners.OUTSIDE_PYRAMID; cleanup(p) }
            }
        }
        v.clear()
        v.flashback = flashback
        v.swarmed = false
        v.region.musicZones.clear()
        v.region.musicZones.add(MusicZone(if (flashback) HYPNOTIZED else MIRAGE, getRegionBorders(v.region.id)))
        for (m in MUMMIES) spawn(v, m[0], Location.create(m[1], m[2], 0)).also { it.isWalks = true; it.walkRadius = 3; it.isRespawn = true }
        refresh(player)
        teleport(player, place(v, at))
        return v
    }

    fun spawn(v: Visit, id: Int, real: Location, facing: Direction? = null): NPC {
        val npc = NPC.create(id, place(v, real), facing ?: Direction.SOUTH)
        npc.isRespawn = false
        npc.isWalks = false
        npc.init()
        if (facing != null) npc.faceLocation(npc.location.transform(facing))
        v.npcs.add(npc)
        return npc
    }

    /** Out of the pyramid, to its door. */
    fun leave(player: Player) {
        teleport(player, IcthlarinListeners.OUTSIDE_PYRAMID)
        cleanup(player)
    }

    fun cleanup(player: Player) {
        val v = held(player) ?: return
        removeAttributes(player, ATTR_VISIT, ATTR_INSIDE)
        v.clear()
        player.properties.isSafeZone = false
        clearLogoutListener(player, LOGOUT)
        Steps.interrupt(player)
        Ceremony.over(player)
        LastFlashback.over(player)
        if (v.flashback && player.isActive && player.interfaceManager.overlay?.id == Screen.TRANCE) closeOverlay(player)
        toPresent(player)
        // a guardian left standing is called again by the jar
        if (I.stage(player) == I.GUARDIAN) stageBack(player, I.FLASHBACK_2)
        refresh(player)
    }

    /** Whoever was saved in a copy, or in the pyramid itself when all shared it, is at its door with the present's things. */
    fun login(player: Player) {
        val inside = getAttribute(player, ATTR_INSIDE, false)
        removeAttribute(player, ATTR_INSIDE)
        toPresent(player)
        if (!inside && !IcthlarinListeners.PYRAMID.insideBorder(player.location.x, player.location.y)) return
        player.location = IcthlarinListeners.OUTSIDE_PYRAMID
        if (I.stage(player) == I.GUARDIAN) stageBack(player, I.FLASHBACK_2)
    }

    private fun stageBack(player: Player, stage: Int) =
        player.questRepository.setStageNonmonotonic(player.questRepository.getQuest(Quests.ICTHLARINS_LITTLE_HELPER), stage)
    fun refresh(player: Player) = player.questRepository.getQuest(Quests.ICTHLARINS_LITTLE_HELPER).updateVarps(player)

    /** In a memory the unholy symbol lies where the jar, or later the holy symbol, lies in the present. */
    fun toPast(player: Player) {
        toPresent(player)
        val present = if (I.stage(player) >= I.HAVE_SYMBOL) I.HOLY_SYMBOL else I.jar(player)
        setAttribute(player, I.ATTR_JAR_HELD, false)
        setAttribute(player, ATTR_PRESENT, present)
        val slot = player.inventory.getSlot(Item(present))
        if (slot >= 0) replaceSlot(player, slot, Item(I.UNHOLY_SYMBOL))
        else addItem(player, I.UNHOLY_SYMBOL)
        if (present in I.JARS) for (jar in I.JARS) while (removeItem(player, jar)) { /* every copy */ }
    }

    fun toPresent(player: Player) {
        val present = getAttribute(player, ATTR_PRESENT, 0)
        if (present == 0) return
        removeAttribute(player, ATTR_PRESENT)
        setAttribute(player, I.ATTR_JAR_HELD, false)
        for (jar in I.JARS) while (removeItem(player, jar)) { /* the memory's */ }
        val slot = player.inventory.getSlot(Item(I.UNHOLY_SYMBOL))
        if (slot >= 0) replaceSlot(player, slot, Item(present)) else if (!inInventory(player, present)) addItem(player, present)
        while (removeItem(player, I.UNHOLY_SYMBOL)) { /* every copy */ }
    }
}

/** How the player gets in, out and about. */
object PyramidScenes {
    private const val OPEN = 2000
    private const val CLOSE = 1999
    private const val TRAPDOOR = 1997
    private const val RUNNING = 1995
    private const val PIT_JUMP = 1992
    private const val PIT_LAND = 1993
    private const val PIT_FALL = 1994
    private const val TRAP_FALL = 2311
    private const val STUMBLE = 9439
    private const val FALL_DAMAGE = 5
    private const val CRUSHER_DAMAGE = 8

    val INSIDE: Location = Location.create(3277, 9171, 0)
    private val WEST_DOOR: Location = Location.create(3280, 9200, 0)
    private val EAST_ROOM: Location = Location.create(3295, 9198, 0)
    private val SOUTH_OF_PIT: Location = Location.create(3292, 9192, 0)
    /** Where a fall ends: the room past the first corridors, out of a trapdoor in its east wall. */
    private val TRAPDOOR_TILE: Location = Location.create(3312, 9180, 0)
    private val BELOW_TRAPDOOR: Location = Location.create(3311, 9180, 0)

    /* ---- into and out of a memory ---- */

    /** The spell's sound and the dark, the memory, and its trance once it has been seen. */
    private fun intoMemory(s: Steps, stage: Int, at: Location, line: String) {
        val p = s.player
        playAudio(p, IcthlarinSounds.HYPNOTISE)
        Screen.toBlack(p)
        s.after(1) { Screen.minimap(p, false) }
        s.after(3) {
            I.setStage(p, stage)
            PyramidMemory.toPast(p)
            PyramidMemory.enter(p, at, true)
        }
        s.after(5) { Screen.minimap(p, true); Screen.fromBlack(p); s.done() }
        runWorldTask(8) {
            if (!PyramidMemory.inMemory(p) || DeathTask.isDead(p)) return@runWorldTask
            Screen.trance(p)
            IcthlarinTalk.play(p, line, from = firstWords(line))
        }
    }

    /** A memory's words come after the scene that brought it on: from its first spoken line. */
    private fun firstWords(key: String) = IcthlarinTalk.lines(key).firstOrNull { it.kind == 'L' }?.b

    /** Out of a memory: to the door, or to [at] in the pyramid of the present; then [line]. */
    fun outOfMemory(player: Player, stage: Int? = null, at: Location? = null, line: (() -> Unit)? = null) {
        val s = Steps.begin(player) ?: return
        closeDialogue(player)
        playAudio(player, IcthlarinSounds.HYPNOTISE)
        Screen.toBlack(player)
        s.after(1) { Screen.minimap(player, false) }
        s.after(3) {
            if (stage != null) I.setStage(player, stage)
            PyramidMemory.toPresent(player)
            if (at != null) { Ceremony.gather(player, PyramidMemory.enter(player, at, false)) }
        }
        if (at != null) s.after(5) { s.done(); Screen.minimap(player, true); Screen.fromBlack(player); line?.invoke() }
        else s.after(3) {
            s.done()
            PyramidMemory.leave(player)
            // the town is outside the pyramid's scenes: held by its own
            val t = Steps.begin(player) ?: return@after
            t.after(4) { t.done(); Screen.minimap(player, true); Screen.fromBlack(player); line?.invoke() }
        }
    }

    /** The first touch of the pyramid's door. */
    fun touchDoor(player: Player) {
        val s = Steps.begin(player) ?: return
        IcthlarinTalk.pickUpCat(player)
        Screen.box(player, IlhBook.box(IcthlarinTalk.FLASHBACK_1))
        s.after(3) {
            closeDialogue(player)
            intoMemory(s, I.FLASHBACK_1, INSIDE, IcthlarinTalk.FLASHBACK_1)
        }
    }

    /** The cat opens the door: into the pyramid, or back into the memory that was left. */
    fun enterPyramid(player: Player) {
        val s = Steps.begin(player) ?: return
        playAudio(player, IcthlarinSounds.HAPPY_MEOW)
        Screen.toBlack(player)
        setAttribute(player, I.ATTR_BEEN_IN, true)
        s.after(1) { Screen.minimap(player, false) }
        s.after(3) {
            val stage = I.stage(player)
            val memory = when (stage) {
                in I.FLASHBACK_2..I.GUARDIAN_DEAD -> WEST_DOOR
                I.FLASHBACK_3, I.DEFILED -> EAST_ROOM
                else -> null
            }
            if (memory != null) PyramidMemory.toPast(player)
            if (stage == I.DEFILED) while (removeItem(player, I.UNHOLY_SYMBOL)) { /* it is in the sarcophagus */ }
            Ceremony.gather(player, PyramidMemory.enter(player, memory ?: INSIDE, memory != null))
            if (memory != null) runWorldTask(5) { if (PyramidMemory.inMemory(player)) Screen.trance(player) }
        }
        s.after(5) { Screen.minimap(player, true); Screen.fromBlack(player); s.done() }
    }

    fun climbOut(player: Player) {
        if (PyramidMemory.inMemory(player)) return IcthlarinTalk.play(player, IcthlarinTalk.LADDER)
        val s = Steps.begin(player) ?: return
        player.animate(Animation(828))
        s.after(1) { s.done(); PyramidMemory.leave(player) }
    }

    /* ---- the pit ---- */

    /** The live game's odds: 31% at level 1, 90% at 99. */
    fun jumpChance(level: Int) = (80 * (99 - level) / 98 + 230 * (level - 1) / 98 + 1) / 256.0

    fun pit(player: Player, pit: Location) {
        val here = PyramidMemory.real(player, player.location)
        val north = here.y <= 9195
        val stage = I.stage(player)
        if (PyramidMemory.inMemory(player) && stage != I.FLASHBACK_1) {
            // a memory begun north of the pit ends there
            if (north) return
            if (stage == I.FLASHBACK_3 || stage == I.DEFILED) return IcthlarinTalk.play(player, IcthlarinTalk.NO_JUMP)
            if (stage != I.GUARDIAN_DEAD || !getAttribute(player, I.ATTR_JAR_HELD, false))
                return IcthlarinTalk.play(player, IcthlarinTalk.FLASHBACK_2, from = firstWords(IcthlarinTalk.FLASHBACK_2))
            return outOfMemory(player, I.FLASHBACK_2_OVER, SOUTH_OF_PIT) {
                IcthlarinTalk.play(player, IcthlarinTalk.REMEMBERED_JAR)
            }
        }
        if (player.settings.runEnergy < 20.0) return IcthlarinTalk.play(player, IcthlarinTalk.TIRED)
        if (north && stage == I.RETURN_JAR) return dejaVu(player, I.FLASHBACK_2, WEST_DOOR, IcthlarinTalk.FLASHBACK_2)
        if (north && stage == I.HAVE_SYMBOL) return dejaVu(player, I.FLASHBACK_3, EAST_ROOM, IcthlarinTalk.FLASHBACK_3)
        jump(player, pit.x, north)
    }

    private fun dejaVu(player: Player, stage: Int, at: Location, key: String) {
        val s = Steps.begin(player) ?: return
        IcthlarinTalk.pickUpCat(player)
        Screen.box(player, IlhBook.box(key))
        s.after(5) {
            closeDialogue(player)
            intoMemory(s, stage, at, key)
        }
    }

    /** One leg of a forced move, in client cycles (30 to a tick); it ends on [to] when its time is up. */
    private fun slide(s: Steps, from: Location, to: Location, start: Int, cycles: Int, facing: Direction, anim: Int, delay: Int = 0) {
        val p = s.player
        val a = PyramidMemory.inst(p, from)
        val b = PyramidMemory.inst(p, to)
        p.updateMasks.register(EntityFlag.ForceMove, ForceMoveCtx(a, b, start, cycles, facing))
        p.animator.forceAnimation(Animation(anim, delay))
        s.after(maxOf(1, (start + cycles) / 30)) { p.properties.teleportLocation = b }
    }

    private fun jump(player: Player, x: Int, north: Boolean) {
        val s = Steps.begin(player) ?: return
        fun tile(y: Int) = Location.create(x, y, 0)
        val legs = if (north) intArrayOf(9191, 9193, 9196, 9197) else intArrayOf(9199, 9197, 9194, 9193)
        val facing = if (north) Direction.NORTH else Direction.SOUTH
        val made = RandomFunction.random(0.0, 1.0) < jumpChance(player.skills.getLevel(Skills.AGILITY))
        val camera = PlayerCamera(player)
        fun at(rx: Int, ry: Int) = PyramidMemory.inst(player, Location.create(rx, ry, 0))
        teleport(player, PyramidMemory.inst(player, tile(legs[0])))
        s.after(1) {
            val from = at(3293, if (north) 9186 else 9204)
            val to = at(x, if (north) 9197 else 9193)
            camera.panTo(from.x, from.y, 475, 100)
            camera.rotateTo(to.x, to.y, 300, 100)
            val along = at(x, if (north) 9185 else 9205)
            camera.panTo(along.x, along.y, 475, 10)
        }
        s.after(3) {
            slide(s, tile(legs[0]), tile(legs[1]), 30, 30, facing, RUNNING)
            playAudio(player, IcthlarinSounds.PIT_JUMP, 10)
        }
        s.after(5) { slide(s, tile(legs[1]), tile(legs[2]), 0, 30, facing, PIT_JUMP) }
        s.after(7) {
            player.settings.updateRunEnergy(15.0)
            if (made) {
                slide(s, tile(legs[2]), tile(legs[3]), 0, 30, facing, PIT_LAND)
                playAudio(player, IcthlarinSounds.PIT_LAND)
                s.after(6) { camera.reset(); s.done() }
            } else {
                player.animator.forceAnimation(Animation(PIT_FALL))
                playAudio(player, IcthlarinSounds.PIT_FALL, 10)
                fall(s, 1)
            }
        }
    }

    /** Down in the dark, and out of the trapdoor. */
    private fun fall(s: Steps, dark: Int) {
        val p = s.player
        s.after(dark) { Screen.toBlack(p) }
        s.after(dark + 1) { Screen.minimap(p, false) }
        s.after(dark + 3) { p.animator.forceAnimation(Animation(-1)); teleport(p, PyramidMemory.inst(p, TRAPDOOR_TILE)); PlayerCamera(p).reset() }
        s.after(dark + 4) { getScenery(PyramidMemory.inst(p, TRAPDOOR_TILE))?.let { animateScenery(p, it, TRAPDOOR) } }
        s.after(dark + 5) {
            teleport(p, PyramidMemory.inst(p, BELOW_TRAPDOOR))
            Screen.minimap(p, true)
            Screen.fromBlack(p)
            playAudio(p, IcthlarinSounds.PIT_SHOOT)
            s.done()
            hurt(p, 2, FALL_DAMAGE)
        }
    }

    private fun hurt(player: Player, ticks: Int, damage: Int) = runWorldTask(ticks) {
        if (PyramidMemory.inPyramid(player) && !DeathTask.isDead(player)) impact(player, damage)
    }

    /* ---- the traps ---- */

    /** The floor gives way: the first corridor's pits lead back to the ladder, the chest's to the room before them. */
    fun trap(player: Player, real: Location) {
        val s = Steps.begin(player) ?: return
        val first = real.y < 9180
        player.animator.forceAnimation(Animation(TRAP_FALL))
        playAudio(player, IcthlarinSounds.PIT_JUMP_FALL)
        s.after(2) { Screen.toBlack(player) }
        s.after(3) { Screen.minimap(player, false) }
        s.after(5) {
            player.animator.forceAnimation(Animation(-1))
            teleport(player, PyramidMemory.inst(player, if (first) INSIDE else BELOW_TRAPDOOR))
        }
        s.after(7) {
            Screen.minimap(player, true)
            Screen.fromBlack(player)
            s.done()
            hurt(player, 1, FALL_DAMAGE)
        }
    }

    /** A crusher strikes whoever ends a tick on its tile, one tick later: a runner passes over it unhurt. */
    fun crusher(player: Player, real: Location) {
        val stood = player.location
        runWorldTask(1) {
            if (player.location != stood || !PyramidMemory.inPyramid(player) || DeathTask.isDead(player)) return@runWorldTask
            val s = Steps.begin(player) ?: return@runWorldTask
            val push = if (real.y in intArrayOf(9170, 9184, 9188)) 1 else -1
            sendMessage(player, "You run into a wall crusher!")
            slide(s, real, real.transform(0, push, 0), 10, 20, if (push == 1) Direction.SOUTH else Direction.NORTH, STUMBLE, 10)
            playAudio(player, IcthlarinSounds.WALL_CRUSHED)
            s.after(1) { hurt(player, 1, CRUSHER_DAMAGE) }
            s.after(2) { s.done() }
        }
    }

    fun swarm(player: Player, near: Location = player.location) {
        val v = PyramidMemory.visit(player) ?: return
        val swarm = NPC.create(SCARAB_SWARM, near)
        swarm.isRespawn = false
        swarm.init()
        v.npcs.add(swarm)
        swarm.animate(Animation(1949))
        player.packetDispatch.sendPositionedGraphic(356, 0, 0, near)
        playAudio(player, IcthlarinSounds.SCARABS_APPEAR, 10)
        runWorldTask(2) { if (swarm.isActive && PyramidMemory.inPyramid(player) && !DeathTask.isDead(player)) swarm.attack(player) }
    }
    private const val SCARAB_SWARM = 2001

    /* ---- the chambers' doors ---- */

    /** Through a chamber's door: it grinds open, and shut behind the player. */
    fun stepThrough(player: Player, door: Scenery, then: (() -> Unit)? = null) {
        val s = Steps.begin(player) ?: return
        val inside = player.location.y <= door.location.y
        val to = door.location.transform(0, if (inside) 1 else 0, 0)
        s.after(1) {
            animateScenery(player, door, OPEN)
            playAudio(player, IcthlarinSounds.SCRAPE)
            player.walkingQueue.reset()
            player.walkingQueue.addPath(to.x, to.y)
            s.after(1) { animateScenery(player, door, CLOSE) }
            s.after(2) { s.done(); then?.invoke() }
        }
    }
}

/** The pyramid, whoever's: nobody dies for good in it during the quest, and a memory has no way out by magic. */
class PyramidZone : MapZone("Sophanem pyramid", true) {
    companion object {
        val INSTANCE = PyramidZone()
        private fun key(x: Int, y: Int) = (x shl 14) or y

        /** The Wall Crushers' (6629) own tiles. */
        val CRUSHERS: Set<Int> = setOf(
            3288 to 9171, 3289 to 9171, 3290 to 9170, 3291 to 9170, 3292 to 9171, 3293 to 9171, 3294 to 9170, 3295 to 9170,
            3296 to 9188, 3297 to 9188, 3299 to 9185, 3299 to 9189, 3300 to 9185, 3300 to 9189,
            3302 to 9184, 3302 to 9188, 3303 to 9184, 3303 to 9188).map { key(it.first, it.second) }.toSet()

        /** The floor that gives way: four places in the first corridor and two on the way to the chest. */
        val TRAPS: Set<Location> = setOf(
            3297 to 9170, 3298 to 9170, 3300 to 9171, 3301 to 9171, 3303 to 9170, 3304 to 9170, 3306 to 9171, 3307 to 9171,
            3304 to 9188, 3305 to 9188, 3307 to 9189, 3308 to 9189).map { Location.create(it.first, it.second, 0) }.toSet()
        fun trapped(real: Location) = real in TRAPS
        /** The corridors' other tiles: the way round them, for the quest guide and the walkers. */
        val SAFE: Set<Location> by lazy {
            ((3296..3309).flatMap { x -> (9170..9171).map { Location.create(x, it, 0) } } +
                (3303..3310).flatMap { x -> (9188..9189).map { Location.create(x, it, 0) } }).filter { it !in TRAPS }.toSet()
        }
        private val SWARM = ZoneBorders(3295, 9175, 3301, 9179)
    }

    override fun death(e: Entity, killer: Entity?): Boolean = e is Player && IcthlarinsLittleHelper.underway(e)

    override fun teleport(e: Entity, type: Int, node: core.game.node.Node?): Boolean {
        if (e is Player && type != -1 && PyramidMemory.inMemory(e)) {
            sendMessage(e, "An outside force seems to be blocking your teleport.")
            return false
        }
        return super.teleport(e, type, node)
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player && !logout) runWorldTask(2) { if (!PyramidMemory.inPyramid(e)) PyramidMemory.cleanup(e) }
        return super.leave(e, logout)
    }

    override fun locationUpdate(e: Entity, last: Location?) {
        val player = e as? Player ?: return
        if (Steps.running(player)) return
        val visit = PyramidMemory.visit(player) ?: return
        val real = PyramidMemory.real(player, player.location)
        when {
            real.z != 0 -> return
            key(real.x, real.y) in CRUSHERS -> PyramidScenes.crusher(player, real)
            trapped(real) -> PyramidScenes.trap(player, real)
            !visit.swarmed && SWARM.insideBorder(real.x, real.y) -> {
                visit.swarmed = true
                sendMessage(player, "You've disturbed a swarm of scarabs!")
                PyramidScenes.swarm(player)
            }
        }
    }
}

/** The sarcophagi round the two chambers. In the third memory the thief has hands for more than the symbol. */
object Sarcophagi {
    private const val GOLD_BAR_NOTED = 2358
    private const val EMERALD_AMULET_U = 1677
    private const val SAPPHIRE_NECKLACE = 1656

    fun search(player: Player) {
        player.animate(Animation(827))
        sendMessage(player, "You search the sarcophagus.")
        when (RandomFunction.random(100)) {
            in 0 until 10 -> { sendChat(player, "Uh, oh."); PyramidScenes.swarm(player) }
            in 10 until 27 -> impact(player, 3)
            in 27 until 43 -> applyPoison(player, player, 10)
            in 43 until 46 -> applyPoison(player, player, 20)
            in 46 until 51 -> treasure(player)
            else -> sendMessage(player, "You don't find anything interesting.")
        }
    }

    private fun treasure(player: Player) {
        val found = getAttribute(player, I.ATTR_TREASURE, 0)
        val item = when (found) {
            0 -> Item(GOLD_BAR_NOTED, 10)
            1 -> Item(EMERALD_AMULET_U)
            2 -> Item(SAPPHIRE_NECKLACE)
            3 -> Item(I.COINS, 1000)
            else -> return sendMessage(player, "You don't find anything interesting.")
        }
        setAttribute(player, I.ATTR_TREASURE, found + 1)
        addItemOrDrop(player, item.id, item.amount)
        sendMessage(player, "You find some treasure!")
    }
}

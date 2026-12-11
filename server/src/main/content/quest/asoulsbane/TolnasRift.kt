package content.quest.asoulsbane

import content.quest.asoulsbane.ASoulsBane.Companion.ANGER_DAMAGEDEALT
import content.quest.asoulsbane.ASoulsBane.Companion.ANGER_DONESPECIAL
import content.quest.asoulsbane.ASoulsBane.Companion.ANGER_DONE
import content.quest.asoulsbane.ASoulsBane.Companion.ANGER_FLAMEPRES
import content.quest.asoulsbane.ASoulsBane.Companion.ANGER_PREY
import content.quest.asoulsbane.ASoulsBane.Companion.ANGER_WEAPONMULTI
import content.quest.asoulsbane.ASoulsBane.Companion.ANGER_WEAPONS
import content.quest.asoulsbane.ASoulsBane.Companion.BRANA
import content.quest.asoulsbane.ASoulsBane.Companion.CONFUSION_DONE
import content.quest.asoulsbane.ASoulsBane.Companion.CONFUSION_FAKES
import content.quest.asoulsbane.ASoulsBane.Companion.CONFUSION_REAL
import content.quest.asoulsbane.ASoulsBane.Companion.CONFU_DOOR6OPEN
import content.quest.asoulsbane.ASoulsBane.Companion.CONFU_DOOR_PRES
import content.quest.asoulsbane.ASoulsBane.Companion.CONFU_HITCOUNT
import content.quest.asoulsbane.ASoulsBane.Companion.FEAR_DONE
import content.quest.asoulsbane.ASoulsBane.Companion.FEAR_ENEMYDOOR
import content.quest.asoulsbane.ASoulsBane.Companion.FEAR_ENEMYDOOR_OLD
import content.quest.asoulsbane.ASoulsBane.Companion.FEAR_EXITLIT
import content.quest.asoulsbane.ASoulsBane.Companion.FEAR_KILLEDTALLY
import content.quest.asoulsbane.ASoulsBane.Companion.FEAR_MONSPRES
import content.quest.asoulsbane.ASoulsBane.Companion.FEAR_REAPER
import content.quest.asoulsbane.ASoulsBane.Companion.FINAL_SEENCUT
import content.quest.asoulsbane.ASoulsBane.Companion.FINAL_TOL_DEAD
import content.quest.asoulsbane.ASoulsBane.Companion.FOUND_TOLNA
import content.quest.asoulsbane.ASoulsBane.Companion.HOPELESS_DONE
import content.quest.asoulsbane.ASoulsBane.Companion.HOPELESS_FORMS
import content.quest.asoulsbane.ASoulsBane.Companion.HOPE_BRIDGEPRES
import content.quest.asoulsbane.ASoulsBane.Companion.HOPE_KILLEDTALLY
import content.quest.asoulsbane.ASoulsBane.Companion.HOPE_MONMES
import content.quest.asoulsbane.ASoulsBane.Companion.IN_ANGER
import content.quest.asoulsbane.ASoulsBane.Companion.IN_CONFUSION
import content.quest.asoulsbane.ASoulsBane.Companion.IN_FEAR
import content.quest.asoulsbane.ASoulsBane.Companion.IN_HOPELESS
import content.quest.asoulsbane.ASoulsBane.Companion.TALKED_LAUNA
import content.quest.asoulsbane.ASoulsBane.Companion.TOLNA
import content.quest.asoulsbane.ASoulsBane.Companion.TOLNA_BEATEN
import content.quest.asoulsbane.ASoulsBane.Companion.TOLNA_HEADS
import content.quest.asoulsbane.ASoulsBane.Companion.WATCHEDCUTSCENE
import content.quest.asoulsbane.ASoulsBane.Companion.setStage
import content.quest.asoulsbane.ASoulsBane.Companion.stage
import content.quest.asoulsbane.ASoulsBane.Companion.unlockMusic
import core.api.*
import core.cache.def.impl.VarbitDefinition
import core.game.dialogue.FacialExpression
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Items

/**
 * Tolna's rift: one private copy per player of the cache's regions 11857-12369 (2944-3135, 5184-5247). Region 47 holds
 * the rooms of anger, fear and confusion and the room of hopelessness with its bridge; region 48 holds the same room
 * without the bridge (where the creatures are fought, the OSRS helper's 3087,5198); region 46 holds Tolna's room on
 * its first floor (the helper's 2984,5212,1). Tiles below are the cache's real tiles, moved into the copy by [at].
 * Leaving, logging out or dying ends the copy; a room not finished starts again (the quest's own rule).
 */
object TolnasRift {
    val SURFACE: Location = Location.create(3309, 3452, 0)
    val TRAINING: Location = Location.create(3297, 9824, 0)
    private val ORIGIN = Location.create(2944, 5184, 0)
    private const val ATTR = "soulsbane:rift"
    const val OWNER = "soulsbane:owner"

    // helper answers (quest_helper fills {attr:...} from these)
    const val HINT_HOLE = "soulsbane:hole"
    const val HINT_BEAST = "soulsbane:beast"

    val RAGE_ENTRY: Location = Location.create(3015, 5244, 0)
    val FEAR_ENTRY: Location = Location.create(3054, 5244, 0)
    val CONF_ENTRY: Location = Location.create(3060, 5210, 0)
    val HOPE_ENTRY: Location = Location.create(3085, 5210, 0)        // the room without the bridge (region 48)
    val HOPE_BRIDGE_ENTRY: Location = Location.create(3021, 5210, 0) // the same room with the bridge (region 47)
    val TOLNA_ENTRY: Location = Location.create(2967, 5211, 1)
    val TOLNA_SPOT: Location = Location.create(2984, 5212, 1)

    private val ANGER_SPOTS = listOf(3027 to 5232, 3022 to 5236, 3031 to 5236, 3020 to 5229, 3033 to 5228, 3026 to 5226, 3018 to 5238, 3029 to 5240)
    val HOLES = intArrayOf(13891, 13892, 13893, 13894, 13895, 13896)
    val HOLE_TILES = listOf(3065 to 5245, 3068 to 5227, 3063 to 5219, 3052 to 5219, 3046 to 5229, 3046 to 5239)
    val HOLE_NAMES = listOf("north-east", "east", "south-east", "south-west", "west", "north-west")
    private val FEAR_CENTRE = 3058 to 5230
    private val CONF_SPOTS = listOf(3054 to 5202, 3058 to 5203, 3059 to 5198, 3055 to 5197, 3056 to 5200)
    val CONF_SPOT_NAMES = listOf("north-west", "north-east", "south-east", "south-west", "centre")
    private val HOPE_SPOTS = listOf(3083 to 5203, 3087 to 5204, 3091 to 5201, 3085 to 5197, 3089 to 5196)
    private val HEAD_SPOTS = listOf(TOLNA_SPOT.transform(0, -3, 0), TOLNA_SPOT.transform(3, 0, 0), TOLNA_SPOT.transform(0, 3, 0))

    const val RAGE_KILLS = 8
    const val FAKE_MISSES = 8

    private val FEAR_LINES = listOf("Hello?", "What's going on?", "What on Gielinor?", "Ahhhh", "Help me!", "Oh no!", "Who's there?",
        "What on Gielinor?", "Is anybody there?", "I can't see!", "What on Gielinor?", "Who's that?", "What on Gielinor?")
    private val FEAR_KILL_LINES = listOf("I don't like looking in these holes but I must!", "I don't feel quite so afraid now.",
        "These holes aren't that spooky.", "This isn't so scary after all!")
    private val HOPE_KILL_LINES = listOf("Is there any end to killing these monsters?", "This is hard work!", "I've almost killed them all now!",
        "Maybe if I kill one more?")

    enum class Room { ANGER, FEAR, CONFUSION, HOPELESS, TOLNA }

    class Rift(val base: Location, val regions: Array<DynamicRegion>) {
        var room = Room.ANGER
        val npcs = ArrayList<NPC>()
        var rageKills = 0
        var reaper: NPC? = null
        var lastHole = -1
        var confRound = 0
        val fakeHits = HashMap<NPC, Int>()
        var hopeKills = 0
        var lastHp = -1
        var heads = 0
        var tolna: NPC? = null
        val respawns = ArrayList<Triple<Int, Int, Location>>() // tick, id, tile
        var tick = 0
    }

    fun rift(p: Player): Rift? = getAttribute<Rift?>(p, ATTR, null)
    fun at(r: Rift, x: Int, y: Int, z: Int = 0): Location = r.base.transform(x - ORIGIN.x, y - ORIGIN.y, z)
    fun at(r: Rift, l: Location): Location = at(r, l.x, l.y, l.z)
    /** A tile of the copy back on the cache's map. */
    fun original(r: Rift, l: Location): Location = Location.create(l.x - r.base.x + ORIGIN.x, l.y - r.base.y + ORIGIN.y, l.z)
    fun inRift(p: Player): Boolean = rift(p)?.let { r -> p.location.x >= r.base.x && p.location.x < r.base.x + 192 && p.location.y >= r.base.y && p.location.y < r.base.y + 64 } ?: false

    /** The nearest walkable tile to a spot (the spots are read off the map by eye, so a wall tile moves aside). */
    fun free(l: Location): Location {
        for (d in 0..5) for (dx in -d..d) for (dy in -d..d) {
            if (maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != d) continue
            val t = l.transform(dx, dy, 0)
            if (RegionManager.isTeleportPermitted(t)) return t
        }
        return l
    }

    fun roomFor(stage: Int): Room = when {
        stage <= ANGER_DONE -> Room.ANGER
        stage <= FEAR_DONE -> Room.FEAR
        stage <= CONFUSION_DONE -> Room.CONFUSION
        stage <= HOPELESS_DONE -> Room.HOPELESS
        else -> Room.TOLNA
    }

    // ---------------------------------------------------------------- entering and leaving

    /** Down the rope: a fresh copy, into the room the player has reached. */
    fun enter(p: Player) {
        rift(p)?.let { leave(p, null) }
        val regions = DynamicRegion.create(ZoneBorders(ORIGIN.x, ORIGIN.y, ORIGIN.x + 192, ORIGIN.y + 64))
        regions[0].setMulticombat(true) // Tolna's room is multicombat
        val r = Rift(regions[0].baseLocation, regions)
        setAttribute(p, ATTR, r)
        registerLogoutListener(p, ATTR) { leave(it, null); it.location = SURFACE }
        p.properties.isSafeZone = true // a death in Tolna's mind is a safe death
        p.properties.safeRespawn = SURFACE
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (rift(p) !== r || !p.isActive) { r.npcs.forEach { if (it.isActive) it.clear() }; return true }
                if (getAttribute<Any?>(p, "cutscene", null) == null && !inRift(p)) { leave(p, null); return true }
                r.tick++
                tick(p, r)
                return false
            }
        })
        enterRoom(p, roomFor(stage(p)))
    }

    fun leave(p: Player, to: Location? = SURFACE) {
        val r = rift(p) ?: return
        r.npcs.forEach { if (it.isActive) it.clear() }
        r.npcs.clear()
        removeAttribute(p, ATTR)
        clearLogoutListener(p, ATTR)
        closeOverlay(p)
        for (w in ANGER_WEAPONS) {
            while (removeItem(p, w)) {}
            if (inEquipment(p, w)) removeItem(p, w, Container.EQUIPMENT)
        }
        setVarbit(p, ANGER_WEAPONMULTI, 0)
        p.properties.isSafeZone = false
        p.properties.safeRespawn = core.ServerConstants.HOME_LOCATION
        if (to != null) teleport(p, to)
    }

    private fun clearRoom(r: Rift) {
        r.npcs.forEach { if (it.isActive) it.clear() }
        r.npcs.clear(); r.respawns.clear(); r.fakeHits.clear(); r.reaper = null; r.tolna = null
    }

    /** The room varbits for a stage: what is already done stays done, what is not starts again. */
    fun roomVarbits(p: Player) {
        val s = stage(p)
        setVarbit(p, ANGER_FLAMEPRES, if (s >= ANGER_DONE) 1 else 0)
        setVarbit(p, ANGER_DONESPECIAL, if (s >= ANGER_DONE) 1 else 0)
        setVarbit(p, ANGER_DAMAGEDEALT, 0)
        setVarbit(p, ANGER_WEAPONMULTI, 0)
        setVarbit(p, FEAR_EXITLIT, if (s >= FEAR_DONE) 1 else 0)
        setVarbit(p, FEAR_KILLEDTALLY, 0); setVarbit(p, FEAR_MONSPRES, 0); setVarbit(p, FEAR_ENEMYDOOR_OLD, 0)
        CONFU_DOOR_PRES.forEach { setVarbit(p, it, if (s >= CONFUSION_DONE) 1 else 0) }
        CONFU_HITCOUNT.forEach { setVarbit(p, it, 0) }
        setVarbit(p, CONFU_DOOR6OPEN, if (s >= CONFUSION_DONE) 1 else 0)
        setVarbit(p, HOPE_BRIDGEPRES, if (s >= HOPELESS_DONE) 1 else 0)
        setVarbit(p, HOPE_KILLEDTALLY, 0); setVarbit(p, HOPE_MONMES, 0)
        FINAL_TOL_DEAD.forEach { setVarbit(p, it, if (s >= TOLNA_BEATEN) 1 else 0) }
        setVarbit(p, FINAL_SEENCUT, if (s >= FOUND_TOLNA) 1 else 0)
    }

    fun enterRoom(p: Player, room: Room) {
        val r = rift(p) ?: return
        clearRoom(r)
        closeOverlay(p)
        r.room = room
        roomVarbits(p)
        val s = stage(p)
        when (room) {
            Room.ANGER -> {
                teleport(p, at(r, RAGE_ENTRY))
                unlockMusic(p, "Wrath and Ruin")
                r.rageKills = 0
                if (s < ANGER_DONE) {
                    openOverlay(p, 315)
                    ANGER_SPOTS.forEachIndexed { i, (x, y) -> spawn(p, r, ANGER_PREY[i % 4], at(r, x, y), aggressive = true) }
                }
                if (s == TALKED_LAUNA) runTask(p, 1) {
                    SoulsBaneCutscenes.RoomPan(p, Room.ANGER) { setStage(p, IN_ANGER) }.start()
                }
            }
            Room.FEAR -> {
                teleport(p, at(r, FEAR_ENTRY))
                unlockMusic(p, "Fear and Loathing")
                r.lastHole = -1
                if (s < FEAR_DONE) newReaperHole(p, -1)
                if (s == ANGER_DONE) runTask(p, 1) { SoulsBaneCutscenes.RoomPan(p, Room.FEAR) { setStage(p, IN_FEAR) }.start() }
                else if (s == IN_FEAR) runTask(p, 1) {
                    sendPlayerDialogue(p, "Hmmm, no light sources. So why can I still see down here? This can't just be a simple dungeon.", FacialExpression.THINKING)
                }
            }
            Room.CONFUSION -> {
                teleport(p, at(r, CONF_ENTRY))
                unlockMusic(p, "Method of Madness")
                r.confRound = 0
                if (s < CONFUSION_DONE) spawnConfusion(p, r)
                if (s == FEAR_DONE) runTask(p, 1) { SoulsBaneCutscenes.RoomPan(p, Room.CONFUSION) { setStage(p, IN_CONFUSION) }.start() }
            }
            Room.HOPELESS -> {
                unlockMusic(p, "No Way Out")
                if (s >= HOPELESS_DONE) teleport(p, at(r, HOPE_BRIDGE_ENTRY))
                else {
                    teleport(p, at(r, HOPE_ENTRY))
                    r.hopeKills = 0
                    r.lastHp = p.skills.lifepoints
                    // the first form only shoots, from where it stands: a wandering one got into a pocket no one could reach
                    HOPE_SPOTS.forEach { (x, y) -> spawn(p, r, HOPELESS_FORMS[0], at(r, x, y), aggressive = true, walks = false) }
                }
                if (s == CONFUSION_DONE) runTask(p, 1) { SoulsBaneCutscenes.RoomPan(p, Room.HOPELESS) { setStage(p, IN_HOPELESS) }.start() }
            }
            Room.TOLNA -> {
                teleport(p, free(at(r, TOLNA_ENTRY)))
                spawn(p, r, BRANA, free(at(r, TOLNA_SPOT.transform(-4, 1, 0))), walks = false)
                when {
                    s <= HOPELESS_DONE -> runTask(p, 1) {
                        setStage(p, FOUND_TOLNA)
                        SoulsBaneCutscenes.FindingTolna(p) { setVarbit(p, FINAL_SEENCUT, 1); spawnHeads(p, r) }.start()
                    }
                    s == FOUND_TOLNA -> spawnHeads(p, r)
                    else -> r.tolna = spawn(p, r, TOLNA, free(at(r, TOLNA_SPOT)), walks = false)
                }
            }
        }
    }

    fun spawn(p: Player, r: Rift, id: Int, l: Location, aggressive: Boolean = false, walks: Boolean = true): NPC {
        val n = NPC(id, free(l))
        n.isRespawn = false
        n.isWalks = walks
        n.isAggressive = aggressive
        setAttribute(n, OWNER, p)
        n.init()
        r.npcs.add(n)
        return n
    }

    fun owner(n: NPC): Player? = getAttribute<Player?>(n, OWNER, null)

    private fun tick(p: Player, r: Rift) {
        // a cutscene's end resets the safe-zone flags; inside the rift a death stays a safe death
        if (getAttribute<Any?>(p, "cutscene", null) == null) { p.properties.isSafeZone = true; p.properties.safeRespawn = SURFACE }
        // anger beasts come back until the rage is full
        val due = r.respawns.filter { it.first <= r.tick }
        r.respawns.removeAll(due)
        if (stage(p) < ANGER_DONE && r.room == Room.ANGER) due.forEach { spawn(p, r, it.second, it.third, aggressive = true) }
        // hopeless creatures take heart whenever the player eats: 75% of a creature's current health back
        if (r.room == Room.HOPELESS && stage(p) < HOPELESS_DONE) {
            val hp = p.skills.lifepoints
            if (r.lastHp >= 0 && hp >= r.lastHp + 2) {
                r.npcs.filter { it.isActive && it.id in HOPELESS_FORMS }.forEach { n ->
                    n.skills.heal(n.skills.lifepoints * 3 / 4)
                }
            }
            r.lastHp = hp
        }
    }

    // ---------------------------------------------------------------- anger

    /** The rack: 1 sword, 2 spear, 3 mace, 4 battleaxe, 0 put back. One weapon from the rack at a time. */
    fun takeFromRack(p: Player, choice: Int) {
        for (w in ANGER_WEAPONS) {
            while (removeItem(p, w)) {}
            if (inEquipment(p, w)) removeItem(p, w, Container.EQUIPMENT)
        }
        if (choice == 0) { setVarbit(p, ANGER_WEAPONMULTI, 0); return }
        if (freeSlots(p) < 1) { sendMessage(p, "You don't have enough inventory space."); setVarbit(p, ANGER_WEAPONMULTI, 0); return }
        addItem(p, ANGER_WEAPONS[choice - 1])
        setVarbit(p, ANGER_WEAPONMULTI, choice)
    }

    /** A hit on an angry creature: ten times over with its own weapon from the rack, nothing with anything else. */
    fun angerHit(weapon: Int, npcId: Int, hit: Int): Int {
        val i = ANGER_PREY.indexOf(npcId)
        return if (i >= 0 && weapon == ANGER_WEAPONS[i] && hit > 0) hit * 10 else 0
    }

    fun angerKill(p: Player, n: NPC) {
        val r = rift(p) ?: return
        r.npcs.remove(n)
        if (stage(p) >= ANGER_DONE) return
        r.rageKills++
        val def = VarbitDefinition.forId(ANGER_DAMAGEDEALT)
        val max = (1 shl (def.endBit - def.startBit + 1)) - 1
        setVarbit(p, ANGER_DAMAGEDEALT, minOf(max, r.rageKills * max / RAGE_KILLS))
        if (r.rageKills < RAGE_KILLS) { r.respawns.add(Triple(r.tick + 10, n.id, n.properties.spawnLocation ?: n.location)); return }
        // full rage: the player yells, spins and the rest of the room is swept away
        closeOverlay(p)
        sendChat(p, "Arrrgghhh!")
        visualize(p, Animation(3804), Graphics(630))
        r.npcs.filter { it.isActive && it.id in ANGER_PREY }.forEach { m ->
            runTask(m, 2) { if (m.isActive) m.clear() }
        }
        r.npcs.removeAll { it.id in ANGER_PREY }
        r.respawns.clear()
        rewardXP(p, core.game.node.entity.skill.Skills.ATTACK, 40.0)
        setVarbit(p, ANGER_DONESPECIAL, 1)
        setVarbit(p, ANGER_FLAMEPRES, 1)
        setStage(p, ANGER_DONE)
        runTask(p, 4) {
            openDialogue(p, SoulsBaneDialogues.Monologue(listOf("Wow! How did I do that? There's something truly mental about this place!")) {
                SoulsBaneCutscenes.TolnaLeaves(p) { setVarbit(p, WATCHEDCUTSCENE, 1, true) }.start()
            })
        }
    }

    // ---------------------------------------------------------------- fear

    private fun newReaperHole(p: Player, old: Int) {
        val next = (0 until 6).filter { it != old }.random()
        setVarbit(p, FEAR_ENEMYDOOR, next)
        setVarbit(p, FEAR_ENEMYDOOR_OLD, maxOf(old, 0))
        setAttribute(p, HINT_HOLE, "the ${HOLE_NAMES[next]} hole")
    }

    /** The quest helper's next move in the fear room (puzzle soulsbane-fear): the reaper while it is out, else Look-inside on
     *  the hole it hides in this time. Null outside the rift or once the fear is beaten. */
    fun fearClicks(p: Player): List<Map<String, Any>>? {
        val r = rift(p) ?: return null
        if (stage(p) >= FEAR_DONE) return null
        r.reaper?.takeIf { it.isActive }?.let { return listOf(linkedMapOf("npc" to it.name, "x" to it.location.x, "y" to it.location.y, "z" to it.location.z, "option" to "Attack")) }
        val (hx, hy) = HOLE_TILES[getVarbit(p, FEAR_ENEMYDOOR)]
        val at = at(r, hx, hy)
        return listOf(linkedMapOf("object" to "Dark hole", "x" to at.x, "y" to at.y, "z" to at.z, "option" to "Look-inside"))
    }

    fun lookInside(p: Player, hole: Int) {
        val r = rift(p) ?: return
        if (stage(p) >= FEAR_DONE) { sendChat(p, FEAR_LINES.random()); return }
        if (hole == r.lastHole) { sendMessage(p, "It's too dark and frightening to search that hole again."); return }
        r.lastHole = hole
        lock(p, 2)
        sendChat(p, FEAR_LINES.random())
        if (r.reaper?.isActive == true || hole != getVarbit(p, FEAR_ENEMYDOOR)) return
        // the jolt: a scary face, then the reaper comes out of the hole
        openOverlay(p, 318)
        runTask(p, 2) { closeOverlay(p) }
        val (hx, hy) = HOLE_TILES[hole]
        val dx = Integer.signum(FEAR_CENTRE.first - hx) * 2
        val dy = Integer.signum(FEAR_CENTRE.second - hy) * 2
        val reaper = spawn(p, r, FEAR_REAPER, at(r, hx + dx, hy + dy), aggressive = true)
        r.reaper = reaper
        setVarbit(p, FEAR_MONSPRES, 1)
        reaper.attack(p)
    }

    fun reaperKill(p: Player, n: NPC) {
        val r = rift(p) ?: return
        r.npcs.remove(n); r.reaper = null
        if (stage(p) >= FEAR_DONE) return
        setVarbit(p, FEAR_MONSPRES, 0)
        val tally = getVarbit(p, FEAR_KILLEDTALLY) + 1
        setVarbit(p, FEAR_KILLEDTALLY, tally)
        if (tally < 5) {
            sendChat(p, FEAR_KILL_LINES[tally - 1])
            newReaperHole(p, getVarbit(p, FEAR_ENEMYDOOR))
            r.lastHole = -1
            return
        }
        removeAttribute(p, HINT_HOLE)
        setStage(p, FEAR_DONE)
        setVarbit(p, FEAR_EXITLIT, 1)
        runTask(p, 2) {
            openDialogue(p, SoulsBaneDialogues.Monologue(listOf("Phew, I don't feel so scared now. This feels like the figment of someone's imagination!")) {
                SoulsBaneCutscenes.TolnaFalls(p) { sendMessage(p, "What's that?") }.start()
            })
        }
    }

    // ---------------------------------------------------------------- confusion

    private fun spawnConfusion(p: Player, r: Rift) {
        r.fakeHits.clear()
        CONFU_HITCOUNT.forEach { setVarbit(p, it, 0) }
        val real = CONF_SPOTS.indices.random()
        var fake = 0
        CONF_SPOTS.forEachIndexed { i, (x, y) ->
            val id = if (i == real) CONFUSION_REAL else CONFUSION_FAKES[fake++]
            val n = spawn(p, r, id, at(r, x, y), aggressive = true)
            if (id != CONFUSION_REAL) r.fakeHits[n] = 0
        }
        setAttribute(p, HINT_BEAST, "the beast that appeared in the ${CONF_SPOT_NAMES[real]} of the room")
    }

    /** The quest helper's confusion beast (puzzle soulsbane-confusion): the real one of this round, to attack. */
    fun realBeast(p: Player): Map<String, Any>? {
        val r = rift(p) ?: return null
        if (stage(p) >= CONFUSION_DONE) return null
        val n = r.npcs.firstOrNull { it.id == CONFUSION_REAL && it.isActive } ?: return null
        // by its type id as well as its tile: the beasts walk, and by the tile alone a fake that wandered nearer got the swing
        return mapOf("target" to mapOf("name" to "${n.name} (${n.id})", "x" to n.location.x, "y" to n.location.y, "z" to n.location.z), "action" to mapOf("option" to "Attack"))
    }

    /** A swing at an illusion: no damage, and after eight it is gone. */
    fun fakeHit(p: Player, n: NPC) {
        val r = rift(p) ?: return
        val hits = (r.fakeHits[n] ?: 0) + 1
        r.fakeHits[n] = hits
        CONFUSION_FAKES.indexOf(n.id).takeIf { it >= 0 }?.let { setVarbit(p, CONFU_HITCOUNT[it], minOf(hits, FAKE_MISSES)) }
        if (hits < FAKE_MISSES) return
        r.fakeHits.remove(n); r.npcs.remove(n)
        runTask(n, 1) { if (n.isActive) n.clear() }
        p.properties.combatPulse.stop()
        sendMessage(p, listOf("Does this creature really exist?", "That monster wasn't even real!").random())
    }

    fun confusionKill(p: Player, n: NPC) {
        val r = rift(p) ?: return
        r.npcs.remove(n)
        if (stage(p) >= CONFUSION_DONE) return
        sendMessage(p, "Those other monsters were just hallucinations!")
        r.npcs.filter { it.id in CONFUSION_FAKES }.forEach { if (it.isActive) it.clear() }
        r.npcs.removeAll { it.id in CONFUSION_FAKES }
        setVarbit(p, CONFU_DOOR_PRES[r.confRound], 1)
        r.confRound++
        if (r.confRound < CONFU_DOOR_PRES.size) { runWorldTask(4) { if (rift(p) === r && r.room == Room.CONFUSION) spawnConfusion(p, r) }; return }
        removeAttribute(p, HINT_BEAST)
        setVarbit(p, CONFU_DOOR6OPEN, 1)
        setStage(p, CONFUSION_DONE)
        runWorldTask(2) {
            openDialogue(p, SoulsBaneDialogues.Monologue(listOf("Aha! The exit is now clear! This Tolna's mind really is a mess.")) {
                SoulsBaneCutscenes.TolnaConfused(p).start()
            })
        }
    }

    /** A confusing door still standing leads nowhere: the player comes out at another of them. */
    fun confusingDoor(p: Player, door: Int) {
        val r = rift(p) ?: return
        if (door == 5 && getVarbit(p, CONFU_DOOR6OPEN) == 1) { enterRoom(p, Room.HOPELESS); return }
        val doors = listOf(3055 to 5205, 3061 to 5204, 3062 to 5199, 3060 to 5195, 3054 to 5195, 3051 to 5200)
        val others = doors.indices.filter { it != door && (it == 5 || getVarbit(p, CONFU_DOOR_PRES[it]) == 0) }
        val (x, y) = doors[others.randomOrNull() ?: door]
        teleport(p, free(at(r, x + Integer.signum(3056 - x), y + Integer.signum(5200 - y))))
    }

    // ---------------------------------------------------------------- hopelessness

    fun hopelessDeath(p: Player, n: NPC) {
        val r = rift(p) ?: return
        r.npcs.remove(n)
        if (stage(p) >= HOPELESS_DONE) return
        val form = HOPELESS_FORMS.indexOf(n.id)
        if (form in 0 until HOPELESS_FORMS.size - 1) {
            // it shrinks, backs away from the player and comes again
            val l = n.location
            val back = l.transform(Integer.signum(l.x - p.location.x) * 3, Integer.signum(l.y - p.location.y) * 3, 0)
            val next = spawn(p, r, HOPELESS_FORMS[form + 1], l, aggressive = false)
            forceWalk(next, free(back), "smart")
            runTask(next, 4) { if (next.isActive) { next.isAggressive = true; next.attack(p) } }
            return
        }
        r.hopeKills++
        setVarbit(p, HOPE_KILLEDTALLY, r.hopeKills)
        setVarbit(p, HOPE_MONMES, r.hopeKills)
        if (r.hopeKills < HOPE_SPOTS.size) { sendChat(p, HOPE_KILL_LINES[r.hopeKills - 1]); return }
        // a flash of bright light and the bridge of hope: the same room, with the bridge
        setStage(p, HOPELESS_DONE)
        setVarbit(p, HOPE_BRIDGEPRES, 1)
        sendGraphics(Graphics(635), p.location)
        val here = original(r, p.location)
        runTask(p, 2) {
            teleport(p, free(at(r, here.x - 64, here.y, here.z)))
            openDialogue(p, SoulsBaneDialogues.Monologue(listOf("A bridge of hope! Tolna should feel that help is at hand by now!")))
        }
    }

    // ---------------------------------------------------------------- Tolna

    private fun spawnHeads(p: Player, r: Rift) {
        r.heads = 0
        TOLNA_HEADS.forEachIndexed { i, id ->
            if (getVarbit(p, FINAL_TOL_DEAD[i]) == 1) { r.heads++; return@forEachIndexed }
            val h = spawn(p, r, id, at(r, HEAD_SPOTS[i]), aggressive = true, walks = i == 2)
            h.attack(p)
        }
    }

    fun headKill(p: Player, n: NPC) {
        val r = rift(p) ?: return
        r.npcs.remove(n)
        val i = TOLNA_HEADS.indexOf(n.id)
        if (i < 0) return
        setVarbit(p, FINAL_TOL_DEAD[i], 1)
        if (FINAL_TOL_DEAD.any { getVarbit(p, it) == 0 }) return
        setStage(p, TOLNA_BEATEN)
        // Tolna's human body appears on the narrow path
        r.tolna = spawn(p, r, TOLNA, at(r, TOLNA_SPOT), walks = false)
    }

    /** After the talk with human Tolna: everyone goes up to the surface. */
    fun tolnaReturns(p: Player) {
        setStage(p, ASoulsBane.TOLNA_SURFACE)
        ASoulsBane.syncSurface(p)
        leave(p, SURFACE)
    }
}

// ---------------------------------------------------------------- the rift's creatures

/** The angry creatures: only their own rack weapon hurts them (ten times over), and they give no experience. */
class AngerBeastBehavior : NPCBehavior(*ASoulsBane.ANGER_PREY) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean =
        TolnasRift.owner(self)?.let { it === attacker } ?: true

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        val p = attacker as? Player ?: return
        val weapon = getItemFromEquipment(p, EquipmentSlot.WEAPON)?.id ?: -1
        val hit = TolnasRift.angerHit(weapon, self.id, state.estimatedHit)
        if (hit <= 0) state.neutralizeHits() else state.estimatedHit = hit
    }

    override fun getXpMultiplier(self: NPC, attacker: Entity): Double = 0.0

    override fun onDeathFinished(self: NPC, killer: Entity) {
        TolnasRift.owner(self)?.let { TolnasRift.angerKill(it, self) }
    }
}

class FearReaperBehavior : NPCBehavior(ASoulsBane.FEAR_REAPER) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean =
        TolnasRift.owner(self)?.let { it === attacker } ?: true

    override fun onDeathFinished(self: NPC, killer: Entity) {
        TolnasRift.owner(self)?.let { TolnasRift.reaperKill(it, self) }
    }
}

/** One confusion beast is real; the illusions take no damage and vanish after eight swings. They spit from range and poison up close. */
class ConfusionBeastBehavior : NPCBehavior(ASoulsBane.CONFUSION_REAL, *ASoulsBane.CONFUSION_FAKES) {
    companion object {
        private val MELEE = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(3816)))
        private val SPIT = MultiSwingHandler(SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(3818), Graphics(636), Graphics(638),
            Projectile.create(null as Entity?, null, 637, 40, 36, 41, 46, 5, 11)))
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean =
        TolnasRift.owner(self)?.let { it === attacker } ?: true

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler {
        val victim = self.properties.combatPulse.getVictim() ?: return original
        return if (victim.location.getDistance(self.location) > self.size()) SPIT else MELEE
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (state.style == CombatStyle.MELEE && state.estimatedHit > 0 && (0 until 4).random() == 0) applyPoison(victim, self, 10)
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (self.id == ASoulsBane.CONFUSION_REAL) return
        state.neutralizeHits()
        (attacker as? Player)?.let { TolnasRift.fakeHit(it, self) }
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (self.id == ASoulsBane.CONFUSION_REAL) TolnasRift.owner(self)?.let { TolnasRift.confusionKill(it, self) }
    }
}

/** Hopeless creatures die three times; the first form only shoots, the smaller ones close in and shoot when they can't. */
class HopelessCreatureBehavior : NPCBehavior(*ASoulsBane.HOPELESS_FORMS) {
    companion object {
        private val MELEE = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(3823)))
        private val SHOT = MultiSwingHandler(SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(3823), Graphics(633), Graphics(635),
            Projectile.create(null as Entity?, null, 634, 40, 36, 41, 46, 5, 11)))
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean =
        TolnasRift.owner(self)?.let { it === attacker } ?: true

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler {
        val victim = self.properties.combatPulse.getVictim() ?: return original
        if (self.id == ASoulsBane.HOPELESS_FORMS[0]) return SHOT
        return if (victim.location.getDistance(self.location) > self.size()) SHOT else MELEE
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        TolnasRift.owner(self)?.let { TolnasRift.hopelessDeath(it, self) }
    }
}

/**
 * Tolna's three heads. Attack speeds by head (OSRS wiki): southern 7 ranged / 8 melee, eastern 5 ranged only,
 * northern 20 ranged / 3 melee. All poison.
 */
class TolnaHeadBehavior : NPCBehavior(*ASoulsBane.TOLNA_HEADS) {
    companion object {
        private val MELEE = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(3829)))
        private val SHOT = MultiSwingHandler(SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(3831), Graphics(639), Graphics(641),
            Projectile.create(null as Entity?, null, 640, 40, 36, 41, 46, 5, 11)))
        private val RANGED_SPEED = intArrayOf(7, 5, 20)
        private val MELEE_SPEED = intArrayOf(8, -1, 3)
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean =
        TolnasRift.owner(self)?.let { it === attacker } ?: true

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler {
        val i = ASoulsBane.TOLNA_HEADS.indexOf(self.id)
        val victim = self.properties.combatPulse.getVictim() ?: return original
        val close = victim.location.getDistance(self.location) <= self.size()
        return if (close && MELEE_SPEED[i] > 0) { self.properties.attackSpeed = MELEE_SPEED[i]; MELEE }
        else { self.properties.attackSpeed = RANGED_SPEED[i]; SHOT }
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (state.estimatedHit > 0 && (0 until 4).random() == 0) applyPoison(victim, self, 10)
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        TolnasRift.owner(self)?.let { TolnasRift.headKill(it, self) }
    }
}

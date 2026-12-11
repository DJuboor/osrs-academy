package content.minigame.gnomeball

import core.api.LoginListener
import core.api.MapArea
import core.api.StartupListener
import core.api.TickListener
import core.api.closeOverlay
import core.api.forceWalk
import core.api.handleAutowalkDoor
import core.api.openDialogue
import core.api.openOverlay
import core.api.rewardXP
import core.api.sendChat
import core.api.sendMessage
import core.api.setInterfaceText
import core.api.spawnProjectile
import core.api.utils.PlayerCamera
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.Option
import core.game.node.entity.Entity
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.appearance.Gender
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.game.container.impl.EquipmentContainer
import core.plugin.Initializable
import core.tools.END_DIALOGUE
import core.tools.RandomFunction
import kotlin.random.Random

/**
 * Gnomeball, on the Gnome Stronghold's pitch, from the 2004 scripts (archive/LostCity .../minigames/game_gnomeball):
 * take the ball from the referee, run at the gnome defence (red, orange and yellow ballers, who tackle a ball carrier
 * and can be tackled back), pass to the green wingers who pass back, or to other players with Pass, and throw through
 * the net with Ranged. Five goals win: 300 Ranged and 300 Agility, and a ball of your own on leaving. Ids are the 2004
 * names' (npc, seq, spotanim, obj and loc packs), which the 530 cache keeps: ballers 621/625/629 (with ball +1, tackled
 * +2, fallen +3), wingers 633/634, referee 635, cheerleaders 636, ball 751, goal 2393, gate 2394; the score is the
 * 530 overlay 139 ("Gnomeball", "Score", child 4).
 */
object Gnomeball {
    const val BALL = 751
    const val GOAL = 2393
    const val GATE = 2394
    const val REFEREE = 635
    const val CHEERLEADER = 636
    const val WINGER = 633
    const val WINGER_BALL = 634
    const val OVERLAY = 139
    const val SCORE_CHILD = 4

    /** original -> (with ball, tackled, fallen) */
    val BALLERS = mapOf(621 to intArrayOf(622, 623, 624), 625 to intArrayOf(626, 627, 628), 629 to intArrayOf(630, 631, 632))
    val CARRIERS = BALLERS.entries.associate { it.value[0] to it.key }

    // 2004 seq ids
    const val NPC_CATCH = 200; const val NPC_THROW = 201; const val NPC_TACKLED = 203; const val NPC_DODGE = 204
    const val NPC_GETUP = 206; const val NPC_TACKLE_FAIL = 207; const val NPC_TACKLE_FAIL_GETUP = 209; const val NPC_TACKLE = 210
    val CHEERS = 211..218
    const val TACKLE = 778; const val TACKLED = 779; const val TACKLE_FAIL = 780; const val CATCH = 782; const val THROW = 783
    const val PICKUP = 827
    const val BALL_GFX = 55

    // the pitch: 2004's gnomeball_zones (mapsquare 37_54)
    val PITCH = arrayOf(ZoneBorders(2387, 3481, 2394, 3496), ZoneBorders(2398, 3481, 2406, 3496),
        ZoneBorders(2384, 3484, 2407, 3492), ZoneBorders(2383, 3487, 2383, 3489))
    val AREA = ZoneBorders(2383, 3481, 2407, 3496)
    val GOAL_TILE = Location(2404, 3488, 0)
    val CENTRE = Location(2396, 3488, 0)
    val OUTSIDE = Location(2382, 3488, 0)
    val CHEER_TILES = listOf(Location(2395, 3495, 0), Location(2397, 3495, 0))

    const val NOT_STARTED = 0; const val TALKED_TO_REF = 1; const val GAME_STARTED = 2
    const val PROGRESS = "/save:gnomeball:progress"
    const val OWED = "/save:gnomeball:owedball"
    const val SCORE = "gnomeball:score"

    val PASS = Option("Pass", 0)

    fun inPitch(l: Location) = l.z == 0 && PITCH.any { it.insideBorder(l) }
    fun progress(p: Player) = p.getAttribute("gnomeball:progress", NOT_STARTED)
    fun holding(p: Player) = p.equipment[EquipmentContainer.SLOT_WEAPON]?.id == BALL
    fun score(p: Player) = p.getAttribute(SCORE, 0)

    /** RuneScript's stat_random: low/256 at level 1 rising to high/256 at 99. */
    fun statRandom(level: Int, low: Int, high: Int): Boolean {
        val chance = low + (high - low) * (level.coerceIn(1, 99) - 1) / 98
        return Random.nextInt(256) < chance
    }

    fun give(p: Player) {
        p.equipment.replace(Item(BALL), EquipmentContainer.SLOT_WEAPON)
        p.appearance.sync()
    }

    fun take(p: Player) {
        if (holding(p)) p.equipment.replace(null, EquipmentContainer.SLOT_WEAPON)
        p.appearance.sync()
    }

    fun later(ticks: Int, action: () -> Unit) {
        GameWorld.Pulser.submit(object : Pulse(ticks.coerceAtLeast(1)) {
            override fun pulse(): Boolean { action(); return true }
        })
    }

    fun showScore(p: Player) = setInterfaceText(p, score(p).toString(), OVERLAY, SCORE_CHILD)

    fun pitchNpcs(): List<NPC> = RegionManager.getLocalNPCs(CENTRE, 16)

    /** Who a gnome is busy with ("%npc_attacking_uid"), and when it last tackled or was tackled. */
    fun carrierOf(n: NPC): Int = n.getAttribute("gb:uid", -1)
    fun lastCombat(n: NPC): Int = n.getAttribute("gb:last", -100)

    /** Any baller holding this player's ball (taken in a tackle), or a winger holding it. */
    fun inPlay(p: Player) = pitchNpcs().any { carrierOf(it) == p.index && (it.id in CARRIERS || it.id == WINGER_BALL) }

    fun reset(p: Player) {
        if (progress(p) > NOT_STARTED) p.setAttribute(PROGRESS, TALKED_TO_REF)
        take(p)
        p.interaction.remove(PASS)
        p.setAttribute(OWED, false)
        p.setAttribute(SCORE, 0)
        for (n in pitchNpcs()) if (carrierOf(n) == p.index) {
            CARRIERS[n.id]?.let { n.transform(it) }
            if (n.id == WINGER_BALL) n.transform(WINGER)
            n.removeAttribute("gb:uid")
        }
    }

    fun removeBalls(p: Player) {
        take(p)
        val n = p.inventory.getAmount(BALL)
        if (n > 0) p.inventory.remove(Item(BALL, n))
    }

    // ---- the referee's throw-in -------------------------------------------------------------------------------------

    fun gameStart(p: Player, ref: NPC) {
        p.setAttribute(PROGRESS, GAME_STARTED)
        if (holding(p)) return
        p.interfaceManager.close()
        sendChat(ref, "Peeeeeeeeeep")
        sendMessage(p, "The ref throws the ball into the air.")
        ref.animate(Animation(NPC_THROW))
        ref.faceLocation(p.location)
        spawnProjectile(ref.location, p.location, BALL_GFX, 36, 40, 34, 26, 60)
        p.faceLocation(ref.location)
        p.animate(Animation(CATCH, 1))
        later(2) {
            if (!p.isActive || !inPitch(p.location) && !AREA.insideBorder(p.location)) return@later
            sendMessage(p, "You jump up and catch it.")
            give(p)
        }
    }

    // ---- shooting -----------------------------------------------------------------------------------------------------

    fun shoot(p: Player, goal: Scenery) {
        if (!inPitch(p.location)) { sendMessage(p, "You may only score while on the pitch."); return }
        if (!holding(p)) { sendMessage(p, "You need a ball in your hand to throw."); return }
        if (p.location.x >= goal.location.x) { sendMessage(p, "You must be in front of the goal."); return }
        sendMessage(p, "You throw the ball at the goal.")
        val cam = PlayerCamera(p)
        cam.panTo(goal.location.x + 3, goal.location.y, 300, 100)
        cam.rotateTo(p.location.x, p.location.y, 250, 100)
        p.lock(5)
        later(1) {
            p.faceLocation(goal.location)
            p.animate(Animation(THROW))
            val dist = p.location.getDistance(goal.location).toInt()
            val land = if (statRandom(p.skills.getLevel(Skills.RANGE), 25, 300 - dist * 5)) goal.location
                else goal.location.transform((Random.nextInt(2) + 1) * (if (Random.nextBoolean()) -1 else 1), (Random.nextInt(2) + 1) * (if (Random.nextBoolean()) -1 else 1), 0)
            spawnProjectile(p.location, land, BALL_GFX, 40, 2, 41, 15, 0)
            take(p)
            later(2) {
                if (land == goal.location) {
                    sendMessage(p, "... and score!")
                    val s = (score(p).coerceAtLeast(0) + 1).coerceAtMost(5)
                    if (s == 5) {
                        sendMessage(p, "You win!")
                        p.setAttribute(OWED, true)
                        p.setAttribute(SCORE, 0)
                        rewardXP(p, Skills.RANGE, 300.0)
                        rewardXP(p, Skills.AGILITY, 300.0)
                    } else {
                        p.setAttribute(SCORE, s)
                        rewardXP(p, Skills.RANGE, ((s + 3) * 10).toDouble())
                    }
                    showScore(p)
                    cam.panTo(goal.location.x - 5, goal.location.y + 2, 300, 10)
                    cam.rotateTo(goal.location.x - 7, goal.location.y + 5, 250, 10)
                    for (n in pitchNpcs()) if (n.id == CHEERLEADER && CHEER_TILES.any { it.withinDistance(n.location, 2) }) sendChat(n, "GOAL")
                } else sendMessage(p, "... and miss.")
                later(3) { cam.reset(); p.unlock() }
            }
        }
    }

    // ---- tackling -----------------------------------------------------------------------------------------------------

    private fun busy(n: NPC) = lastCombat(n) + 4 > GameWorld.ticks

    private fun down(n: NPC, as_: Int, ticks: Int, getUp: Int) {
        val original = n.getAttribute("gb:original", n.id)
        n.transform(as_)
        later(ticks) { n.transform(original); n.animate(Animation(getUp)); n.removeAttribute("gb:uid") }
    }

    /** A player tackles a baller with no ball ([low]/[high] the 2004 agility odds). */
    fun tackle(p: Player, n: NPC, low: Int, high: Int) {
        if (holding(p)) { sendMessage(p, "You may not tackle when you have a ball."); return }
        if (busy(n)) { sendMessage(p, "That gnome is being tackled."); return }
        n.removeAttribute("gb:uid")
        n.setAttribute("gb:last", GameWorld.ticks)
        n.walkingQueue.reset()
        p.faceLocation(n.location); n.faceLocation(p.location)
        if (statRandom(p.skills.getLevel(Skills.AGILITY), low, high)) {
            p.animate(Animation(TACKLE, 1)); n.animate(Animation(NPC_TACKLED, 1))
            n.setAttribute("gb:original", BALLERS.keys.firstOrNull { it == n.id } ?: n.id)
            later(1) { down(n, BALLERS[n.getAttribute("gb:original", n.id)]?.get(1) ?: n.id, 10, NPC_GETUP) }
        } else {
            p.animate(Animation(TACKLE_FAIL, 1)); n.animate(Animation(NPC_DODGE, 1))
        }
    }

    /** A player tackles the baller holding a ball: won, the ball is theirs. */
    fun tackleCarrier(p: Player, n: NPC) {
        if (holding(p)) { sendMessage(p, "You may not tackle when you have a ball."); return }
        if (busy(n)) { sendMessage(p, "That gnome is being tackled."); return }
        n.setAttribute("gb:last", GameWorld.ticks)
        n.walkingQueue.reset()
        p.faceLocation(n.location); n.faceLocation(p.location)
        val original = CARRIERS[n.id] ?: return
        if (statRandom(p.skills.getLevel(Skills.AGILITY), 30, 220)) {
            n.transform(original)
            p.animate(Animation(TACKLE, 1)); n.animate(Animation(NPC_TACKLED, 1))
            later(1) {
                give(p)
                n.setAttribute("gb:original", original)
                down(n, BALLERS.getValue(original)[1], 10, NPC_GETUP)
            }
        } else {
            p.animate(Animation(TACKLE_FAIL, 1)); n.animate(Animation(NPC_DODGE, 1))
        }
    }

    /** A baller's own tackle on a ball carrier who came within its reach. */
    fun gnomeTackles(n: NPC, p: Player) {
        n.walkingQueue.reset()
        n.faceLocation(p.location)
        n.setAttribute("gb:last", GameWorld.ticks)
        val original = n.id
        if (!statRandom(p.skills.getLevel(Skills.AGILITY), 30, 200) && holding(p)) {
            n.transform(BALLERS.getValue(original)[0])
            n.animate(Animation(NPC_TACKLE))
            p.walkingQueue.reset()
            p.pulseManager.clear()
            p.impactHandler.manualHit(p, Random.nextInt(2) + 1, HitsplatType.NORMAL)
            p.animate(Animation(TACKLED))
            take(p)
            n.setAttribute("gb:uid", p.index)
        } else {
            n.animate(Animation(NPC_TACKLE_FAIL))
            n.setAttribute("gb:original", original)
            down(n, BALLERS.getValue(original)[2], 5, NPC_TACKLE_FAIL_GETUP)
        }
    }

    // ---- passing ------------------------------------------------------------------------------------------------------

    fun passToWinger(p: Player, n: NPC) {
        if (!inPitch(p.location)) { sendMessage(p, "You cannot pass to a player from off the pitch."); return }
        if (!holding(p)) { sendMessage(p, "You need a ball in your hand to throw."); return }
        if (n.id == WINGER_BALL) { sendMessage(p, "The gnome already has a ball."); return }
        if (lastCombat(n) + 8 > GameWorld.ticks) { sendMessage(p, "This gnome is helping someone else at the moment."); return }
        sendMessage(p, "You throw the ball.")
        p.animate(Animation(THROW))
        take(p)
        spawnProjectile(p.location, n.location, BALL_GFX, 40, 36, 41, 15, 5)
        n.animate(Animation(NPC_CATCH, 2))
        n.faceLocation(p.location)
        n.setAttribute("gb:uid", p.index)
        n.setAttribute("gb:last", GameWorld.ticks)
        later(1) {
            n.transform(WINGER_BALL)
            n.setAttribute("gb:pass-at", GameWorld.ticks + 2 + Random.nextInt(10))
            later(60) { if (n.id == WINGER_BALL && carrierOf(n) == p.index) { n.transform(WINGER); n.removeAttribute("gb:uid") } }
        }
    }

    private fun wingerPassBack(n: NPC, p: Player) {
        sendMessage(p, "The gnome passes the ball back.")
        spawnProjectile(n.location, p.location, BALL_GFX, 36, 40, 34, 15, 6)
        n.animate(Animation(NPC_THROW))
        p.animate(Animation(CATCH, 1))
        p.faceLocation(n.location)
        n.faceLocation(p.location)
        later(1) {
            n.transform(WINGER)
            n.removeAttribute("gb:uid")
            if (p.isActive && inPitch(p.location) && !holding(p)) give(p)
        }
    }

    fun passToPlayer(p: Player, other: Player, fromInventory: Boolean) {
        val mine = inPitch(p.location)
        val theirs = inPitch(other.location)
        if (other.interfaceManager.isOpened) { sendMessage(p, "${other.username} is busy."); return }
        if (mine && !theirs) { sendMessage(p, "${other.username} is not playing gnomeball."); return }
        if (mine && !holding(p)) { sendMessage(p, "You need a ball in your hand to throw."); return }
        if (!mine && p.equipment[EquipmentContainer.SLOT_WEAPON] != null) { sendMessage(p, "You need your right hand free to pass a ball."); return }
        if (!mine && theirs) { sendMessage(p, "You cannot pass to someone in the game from here."); return }
        if (other.equipment[EquipmentContainer.SLOT_WEAPON] != null) {
            sendMessage(p, "${other.username} has something in ${if (other.appearance.gender == Gender.FEMALE) "her" else "his"} hand."); return
        }
        if (mine && theirs) {
            if (inPlay(other)) { sendMessage(p, "They already have a ball in play."); return }
            take(p)
        } else if (fromInventory) {
            if (!p.inventory.remove(Item(BALL, 1))) return
        } else return
        sendMessage(p, "You throw the ball in play.")
        p.animate(Animation(THROW))
        spawnProjectile(p.location, other.location, BALL_GFX, 40, 40, 41, 15, 5)
        other.faceLocation(p.location)
        other.animate(Animation(CATCH))
        give(other)
    }

    // ---- the pitch, once a tick ---------------------------------------------------------------------------------------

    fun tick() {
        val npcs = pitchNpcs()
        if (npcs.isEmpty()) return
        val players = RegionManager.getLocalPlayers(CENTRE, 16).filter { inPitch(it.location) }
        for (n in npcs) {
            when {
                n.id in BALLERS && players.isNotEmpty() && !busy(n) -> {
                    // gnomeball_tackler: a ball carrier in sight within 4
                    val target = players.filter { holding(it) && it.location.withinDistance(n.location, 4) }.minByOrNull { it.location.getDistance(n.location) } ?: continue
                    if (target.location.withinDistance(n.location, 1)) gnomeTackles(n, target)
                    else if (!n.walkingQueue.isMoving) forceWalk(n, target.location, "smart")
                }
                n.id == WINGER_BALL -> {
                    val p = players.firstOrNull { it.index == carrierOf(n) } ?: continue
                    if (GameWorld.ticks >= n.getAttribute("gb:pass-at", 0) && !holding(p) && p.inventory.getAmount(BALL) < 1) wingerPassBack(n, p)
                }
                n.id == CHEERLEADER && GameWorld.ticks % 5 == 0 && Random.nextInt(2) == 0 -> n.animate(Animation(CHEERS.random()))
            }
        }
    }

    /** The 2004 map's gnomes (m37_54), spawned once at startup; the cheerleaders are already in the spawn list. */
    fun spawn() {
        fun put(id: Int, x: Int, y: Int, walks: Boolean) = NPC(id, Location(x, y, 0)).also {
            it.isWalks = walks; it.walkRadius = if (walks) 4 else 0; it.isNeverWalks = !walks
            it.setAttribute("gb:original", id)
        }.init()
        put(REFEREE, 2384, 3488, false)
        for (y in intArrayOf(3484, 3487, 3489, 3492)) put(629, 2391, y, true)
        for (y in intArrayOf(3485, 3487, 3489, 3491)) put(625, 2396, y, true)
        for (y in 3483..3493 step 2) put(621, 2400, y, true)
        put(WINGER, 2393, 3483, true)
        put(WINGER, 2393, 3493, true)
    }
}

class GnomeballListeners : InteractionListener {
    override fun defineListeners() {
        on(Gnomeball.GOAL, IntType.SCENERY, "shoot") { player, node ->
            Gnomeball.shoot(player, node as Scenery); true
        }
        on(Gnomeball.GATE, IntType.SCENERY, "open") { player, node ->
            gate(player, node as Scenery); true
        }
        on(intArrayOf(621, 625), IntType.NPC, "tackle") { player, node -> Gnomeball.tackle(player, node as NPC, 30, 200); true }
        on(629, IntType.NPC, "tackle") { player, node -> Gnomeball.tackle(player, node as NPC, 30, 220); true }
        on(Gnomeball.CARRIERS.keys.toIntArray(), IntType.NPC, "tackle") { player, node -> Gnomeball.tackleCarrier(player, node as NPC); true }
        on(Gnomeball.WINGER, IntType.NPC, "pass-to") { player, node -> Gnomeball.passToWinger(player, node as NPC); true }
        on(Gnomeball.WINGER_BALL, IntType.NPC, "talk-to") { player, _ -> sendMessage(player, "The gnome is not interested in chatting."); true }
        on(IntType.PLAYER, "pass") { player, node ->
            Gnomeball.passToPlayer(player, node as Player, false); true
        }
        onUseWith(IntType.PLAYER, -1, Gnomeball.BALL) { player, _, with ->
            Gnomeball.passToPlayer(player, with as Player, true); true
        }
        on(Gnomeball.BALL, IntType.ITEM, "drop") { player, node ->
            if (!Gnomeball.inPitch(player.location)) return@on false
            sendMessage(player, "The ball magically returns to the ref as you put it down.")
            player.inventory.remove(node as Item)
            player.animate(Animation(Gnomeball.PICKUP))
            true
        }
    }

    private fun gate(p: Player, gate: Scenery) {
        val exiting = p.location.x > gate.location.x
        if (!exiting) {
            val hands = listOf(EquipmentContainer.SLOT_WEAPON, EquipmentContainer.SLOT_SHIELD).filter { p.equipment[it] != null }
            if (p.inventory.freeSlots() < hands.size) { sendMessage(p, "You do not have free inventory space for what you carry."); return }
            for (slot in hands) {
                val item = p.equipment[slot] ?: continue
                if (item.id == Gnomeball.BALL) continue
                p.equipment.replace(null, slot)
                p.inventory.add(item)
            }
            p.appearance.sync()
            handleAutowalkDoor(p, gate)
            if (Gnomeball.holding(p) || p.inventory.getAmount(Gnomeball.BALL) > 0) {
                sendMessage(p, "The ref takes your ball for safe keeping. You will get it back when you leave.")
                Gnomeball.removeBalls(p)
                p.setAttribute(Gnomeball.OWED, true)
            }
            p.interaction.set(Gnomeball.PASS)
            return
        }
        handleAutowalkDoor(p, gate)
        if (p.getAttribute("gnomeball:owedball", false)) {
            Gnomeball.take(p)
            if (p.inventory.freeSlots() == 0) {
                Gnomeball.reset(p)
                Gnomeball.give(p)
                return
            }
            Gnomeball.reset(p)
            p.inventory.add(Item(Gnomeball.BALL))
            return
        }
        Gnomeball.removeBalls(p)
        Gnomeball.reset(p)
    }
}

/** The pitch's surroundings: the score overlay inside; called out of a game on leaving. */
class GnomeballArea : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> = arrayOf(Gnomeball.AREA)

    override fun areaEnter(entity: Entity) {
        if (entity !is Player) return
        openOverlay(entity, Gnomeball.OVERLAY)
        Gnomeball.showScore(entity)
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity !is Player) return
        closeOverlay(entity)
        if (logout) return
        if (Gnomeball.progress(entity) == Gnomeball.GAME_STARTED) {
            sendMessage(entity, "You hear the ref call you out of the game as you leave.")
            Gnomeball.removeBalls(entity)
            Gnomeball.reset(entity)
        }
    }
}

class GnomeballEvents : StartupListener, LoginListener, TickListener {
    override fun startup() = Gnomeball.spawn()

    /** Logged out on the pitch: back outside the gate, called out of the game (a ball owed is kept in hand, as 2004 did). */
    override fun login(player: Player) {
        if (!Gnomeball.AREA.insideBorder(player.location)) return
        player.properties.teleportLocation = Gnomeball.OUTSIDE
        if (Gnomeball.progress(player) > Gnomeball.NOT_STARTED) player.setAttribute(Gnomeball.PROGRESS, Gnomeball.TALKED_TO_REF)
        if (Gnomeball.holding(player) && !player.getAttribute("gnomeball:owedball", false)) Gnomeball.take(player)
        player.setAttribute(Gnomeball.OWED, false)
        player.setAttribute(Gnomeball.SCORE, 0)
    }

    override fun tick() {
        try { Gnomeball.tick() } catch (e: Exception) { core.api.log(this::class.java, core.tools.Log.ERR, "gnomeball: $e") }
    }
}

@Initializable
class GnomeballRefereeDialogue(player: Player? = null) : DialoguePlugin(player) {
    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        openDialogue(player, GnomeballRefereeFile(npc), npc)
        return true
    }

    override fun newInstance(player: Player?): DialoguePlugin = GnomeballRefereeDialogue(player)
    override fun getIds(): IntArray = intArrayOf(Gnomeball.REFEREE)
}

/** The referee, word for word from 2004's gnomeball_referee.rs2. */
class GnomeballRefereeFile(private val ref: NPC?) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        val ref = ref ?: npc ?: return end()
        when (stage) {
            0 -> when {
                Gnomeball.progress(p) == Gnomeball.NOT_STARTED -> npcl(FacialExpression.HAPPY, "Hi, welcome to Gnomeball. It's pretty simple really: You take the ball from me, charge at the gnome defence and try to throw the ball through the net using your ranged skill.").also { stage = 10 }
                Gnomeball.progress(p) == Gnomeball.GAME_STARTED && (Gnomeball.inPlay(p) || Gnomeball.holding(p)) ->
                    npcl(FacialExpression.NEUTRAL, "You have a ball in play. Do you need to hear the rules again?").also { stage = 30 }
                Gnomeball.progress(p) == Gnomeball.GAME_STARTED -> npcl(FacialExpression.HAPPY, "Have a new ball!").also { stage = 60 }
                else -> npcl(FacialExpression.NEUTRAL, "Hi, welcome back to Gnomeball. Would you like to hear the rules again?").also { stage = 40 }
            }
            10 -> npcl(FacialExpression.NEUTRAL, "It's a rough game but great fun. It's also great for improving agility. So do you fancy a game?").also { stage++ }
            11 -> options("Looks too dangerous for me!", "Okay then, I'll have a go.").also { stage++ }
            12 -> when (buttonID) {
                1 -> playerl(FacialExpression.NEUTRAL, "Looks too dangerous for me!").also { stage = 13 }
                else -> playerl(FacialExpression.NEUTRAL, "Okay then, I'll have a go.").also { stage = 14 }
            }
            13 -> npcl(FacialExpression.NEUTRAL, "You may be right, we've seen humans die on this field.").also { stage = END_DIALOGUE }
            14 -> npcl(FacialExpression.NEUTRAL, "Great stuff! There are few rules to Gnomeball, so it can get a bit rough.").also { stage = 21 }
            // the rules (also "Yes please.")
            20 -> npcl(FacialExpression.HAPPY, "It's pretty simple really: You take the ball from me, charge at the gnome defence and try to throw the ball through the net using your ranged skill.").also { stage = 25 }
            25 -> npcl(FacialExpression.NEUTRAL, "It's a rough game but great fun. It's also great for improving agility.").also { stage = 21 }
            21 -> npcl(FacialExpression.NEUTRAL, "You can pass to the green winger gnomes. Then you can make a run and they'll pass back. Otherwise, if you're feeling brave, you can just charge and dodge.").also { stage++ }
            22 -> playerl(FacialExpression.NEUTRAL, "Sounds easy enough.").also { stage++ }
            23 -> npcl(FacialExpression.NEUTRAL, "The main aim is to leave with no broken limbs. I think you should be fine.").also { stage = 59 }
            30 -> options("Yes please.", "No thanks.").also { stage++ }
            31 -> when (buttonID) {
                1 -> playerl(FacialExpression.NEUTRAL, "Yes please.").also { stage = 20 }
                else -> playerl(FacialExpression.NEUTRAL, "No thanks.").also { stage = 32 }
            }
            32 -> npcl(FacialExpression.NEUTRAL, "Okay, good luck.").also { stage = END_DIALOGUE }
            40 -> options("Yes please.", "I just want to play.", "No, I don't want to play.").also { stage++ }
            41 -> when (buttonID) {
                1 -> playerl(FacialExpression.NEUTRAL, "Yes please.").also { stage = 20 }
                2 -> playerl(FacialExpression.NEUTRAL, "I just want to play.").also { stage = 42 }
                else -> playerl(FacialExpression.NEUTRAL, "No, I don't want to play.").also { stage = 43 }
            }
            42 -> npcl(FacialExpression.NEUTRAL, "Okay... Let's play GNOMEBALL!").also { stage = 59 }
            43 -> npcl(FacialExpression.NEUTRAL, "Okay, never mind. Maybe next time...").also { stage = END_DIALOGUE }
            // ~gnomeball_game_start
            59 -> {
                if (Gnomeball.progress(p) == Gnomeball.NOT_STARTED) p.setAttribute(Gnomeball.PROGRESS, Gnomeball.TALKED_TO_REF)
                stage = 60; handle(componentID, buttonID)
            }
            60 -> when {
                Gnomeball.holding(p) -> { p.setAttribute(Gnomeball.PROGRESS, Gnomeball.GAME_STARTED); npcl(FacialExpression.NEUTRAL, "The ball you have in your hand is fine to play with... Game on.").also { stage = END_DIALOGUE } }
                p.inventory.getAmount(Gnomeball.BALL) > 0 -> {
                    p.inventory.remove(Item(Gnomeball.BALL, p.inventory.getAmount(Gnomeball.BALL)))
                    npcl(FacialExpression.NEUTRAL, "Ahh I see you have your own ball. We can't play with that; I'll give it back when you leave.").also { stage = 61 }
                }
                else -> { end(); Gnomeball.gameStart(p, ref) }
            }
            61 -> { end(); Gnomeball.gameStart(p, ref) }
        }
    }
}

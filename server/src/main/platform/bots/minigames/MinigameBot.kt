package platform.bots.minigames

import core.game.interaction.DestinationFlag
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.interaction.MovementPulse
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.global.action.PickupHandler
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.game.node.entity.combat.CombatStyle
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.ChatMessage
import core.game.container.impl.EquipmentContainer
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import kotlin.random.Random

/** One minigame bot: its player, its profile, its brain's memory, and the behaviour toolkit the brains share. The player
 *  is an AIPlayer a controller spawned, or an environment's character a scripted fighter plays ([platform.rl.Scripted]). */
class MinigameBot(val player: Player, profile: BotProfile) {
    /** Its part, levels and gear tier; [PopulationController.refit] gives it another for the game it is about to play. */
    var profile = profile
        internal set
    /** the world tick before which the bot does not decide again (its reaction time) */
    var nextAct = 0
    /** games finished; the controller retires the bot after [gamesToPlay] */
    var gamesPlayed = 0
    val gamesToPlay = Random.nextInt(1, 5)
    /** what the brain is doing, for its own memory and for anyone debugging */
    var task = "idle"
    /** the brain's memory between decisions */
    val memory = HashMap<String, Any?>()
    /** the side or team the controller has given it, if any */
    var side: Any? = null
    var retiring = false

    val name: String get() = player.username
    private companion object {
        const val STUCK = 12
        /** Ticks a waiting bot stands between its few steps about the place (about 20 s to a minute at 600 ms). */
        val IDLE_STAND = 30..100
        /** Tiles past an idle spot's radius within which a bot is already there and waits rather than walks over. */
        const val IDLE_REACH = 6
        /** Tiles tried for a waiting spot: a statue or table among them leaves a bot far off standing where it is. */
        const val IDLE_PICKS = 6
        /** Tiles a waiting bot shifts at most from where it stands. */
        const val IDLE_STEP = 2
    }
    val now: Int get() = GameWorld.ticks
    val hp: Int get() = player.skills.lifepoints
    val maxHp: Int get() = player.skills.maximumLifepoints

    /** True once the bot's reaction delay has passed; [acted] starts the next one. */
    fun ready() = now >= nextAct
    fun acted(extra: Int = 0) { nextAct = now + profile.competence.reaction.random() + extra }

    /**
     * Busy with something it started: walking, a skilling or combat pulse, a lock. A walk to
     * something it can't reach that leaves it standing still is given up, as a player gives up a click.
     */
    fun busy(): Boolean {
        val here = player.location
        if (here.x != still.x || here.y != still.y || here.z != still.z) { still = Location(here.x, here.y, here.z); stillSince = now }
        if (player.pulseManager.current is MovementPulse && now - stillSince > STUCK && !fighting()) {
            player.pulseManager.clear()
            stillSince = now
            // and a step aside: standing on a stile or in a doorway is often why the walk found no way
            step(player.location.transform(Random.nextInt(-2, 3), Random.nextInt(-2, 3), 0))
            return true
        }
        // (not the interaction script: a finished one, like a force field's forced walk, can stay set)
        return player.walkingQueue.isMoving || player.pulseManager.hasPulseRunning() || player.locks.isMovementLocked
    }
    private var still = Location(0, 0, 0)
    private var stillSince = 0

    /** A mistake: now and then a bot dithers, wanders a step or two, and decides again later. */
    fun fumble(): Boolean {
        // only an idle bot dithers: not one on its way somewhere or in a fight
        if (Route.travelling(this) || fighting() || Random.nextDouble() >= profile.competence.mistakeRate) return false
        task = "dithering"
        // its step or two is a waiting bot's next few steps: a dither between them is a moment's hesitation
        if (idleStepDue()) step(player.location.transform(Random.nextInt(-2, 3), Random.nextInt(-2, 3), 0))
        acted(Random.nextInt(2, 6))
        return true
    }

    // ---- moving -------------------------------------------------------------------------------------------------

    /** Within [d] tiles of [loc] on its floor, counting diagonals as one (a tile diagonal to an object is beside it). */
    fun near(loc: Location, d: Int) = player.location.z == loc.z && maxOf(Math.abs(player.location.x - loc.x), Math.abs(player.location.y - loc.y)) <= d

    /** Walks toward [loc] as a click on the map would; a far target is approached a pathfinder's span at a time. */
    fun walkTo(loc: Location) {
        player.pulseManager.clear() // a walk click ends whatever the bot was doing
        val from = player.location
        val dx = loc.x - from.x; val dy = loc.y - from.y
        val far = maxOf(Math.abs(dx), Math.abs(dy))
        if (far <= 20) { step(loc); return }
        // a point a span along the straight line there; when the pathfinder finds no way to that point (it lies in a
        // rock, a pool, a walled plot) a nearer one, then one off to either side: a bot whose one point had no way to it
        // stood where it was until its game ended
        for (span in intArrayOf(20, 12)) {
            val sx = dx * span / far; val sy = dy * span / far
            for ((ox, oy) in arrayOf(0 to 0, -sy / 2 to sx / 2, sy / 2 to -sx / 2, -sy to sx, sy to -sx)) if (step(from.transform(sx + ox, sy + oy, 0))) return
        }
    }

    /** Walks to [target] or as near as there is a way; false when there is none at all. */
    private fun step(target: Location): Boolean {
        val path = Pathfinder.find(player, target, true, Pathfinder.SMART)
        val end = path.points.peekLast()
        if (!path.isSuccessful || end == null || (end.x == player.location.x && end.y == player.location.y)) return false
        path.walk(player)
        return true
    }

    /**
     * Waits about [centre] the way people wait in a lobby: standing, and a step or two from where it stands now and then
     * ([IDLE_STAND] ticks apart), never across the area. A bot well away from it walks over at once.
     */
    fun idleAround(centre: Location, radius: Int) {
        val there = near(centre, radius + IDLE_REACH)
        if (there && !idleStepDue()) return
        fun r(d: Int) = Random.nextInt(-d, d + 1)
        // a tile one can stand on: one in a wall or under a table had the pathfinder search the whole area for a way to
        // it, for every idle bot in a lobby, most of a bot-heavy tick
        val to = (1..IDLE_PICKS).map { if (there) player.location.transform(r(IDLE_STEP), r(IDLE_STEP), 0) else centre.transform(r(radius), r(radius), 0) }
            .firstOrNull { (!there || it.withinDistance(centre, radius)) && core.game.world.map.RegionManager.isTeleportPermitted(it) } ?: return
        walkTo(to)
    }

    /** Whether a waiting bot may take its next few steps, starting the stand after them; a bot that has just begun to
     *  wait stands first. (A new tile every few seconds is pacing, not waiting.) */
    private fun idleStepDue(): Boolean {
        val next = memory["idle:next"] as? Int ?: (now + IDLE_STAND.random()).also { memory["idle:next"] = it }
        if (now < next) return false
        memory["idle:next"] = now + IDLE_STAND.random()
        return true
    }

    /** Runs back toward [to], dropping the fight. */
    fun flee(to: Location) {
        player.properties.combatPulse.stop()
        task = "fleeing"
        walkTo(to)
    }

    // ---- acting on things ---------------------------------------------------------------------------------------

    /**
     * Clicks [option] on [node], exactly as the client's option packet does: the content's InteractionListener if
     * it has one (it walks there first), else the node's own option handler. False when nothing handles it.
     */
    fun interact(node: Node, option: String): Boolean {
        Route.stop(this)
        val type = when (node) { is Scenery -> IntType.SCENERY; is NPC -> IntType.NPC; is Player -> IntType.PLAYER; is GroundItem -> IntType.GROUNDITEM; is Item -> IntType.ITEM; else -> return false }
        if (InteractionListeners.run(node.id, type, option, player, node)) return true
        val opt = node.interaction.options.firstOrNull { it != null && it.name.equals(option, true) } ?: return false
        node.interaction.handle(player, opt)
        return true
    }

    /** Uses the carried [itemId] on [node], as dragging an item onto it does. */
    fun useItemOn(itemId: Int, node: Node): Boolean {
        Route.stop(this)
        val slot = player.inventory.getSlot(Item(itemId))
        if (slot < 0) return false
        val item = player.inventory.get(slot)
        val type = when (node) { is Scenery -> IntType.SCENERY; is NPC -> IntType.NPC; is Player -> IntType.PLAYER; is Item -> IntType.ITEM; else -> return false }
        return InteractionListeners.run(item, node, type, player)
    }

    /** Walks next to [node], then does [action]: for a game action with no click of its own (a kiln's menu choice). */
    fun reachThen(node: Node, action: () -> Unit) {
        Route.stop(this)
        player.pulseManager.run(object : MovementPulse(player, node, if (node is Entity) DestinationFlag.ENTITY else DestinationFlag.OBJECT) {
            override fun pulse(): Boolean { player.faceLocation(node.location); action(); return true }
        })
    }

    fun attack(target: Entity) { Route.stop(this); task = "fighting ${(target as? Player)?.username ?: target.name}"; player.attack(target) }

    fun fighting() = player.properties.combatPulse.isAttacking || player.inCombat()

    /**
     * Spec switching, as players did: in a fight with energy for it, now and then (more often on a hurt target) the bot
     * wields the spec weapon from its pack ([Gear.SPEC]), turns the special bar on and swings; once the energy is spent
     * or the fight is over it wields its main weapon ([Gear.MAIN]) and shield again. A bow that specs itself only needs
     * the bar. The game's own rules (a duel's, an arena's) still decide whether the spec lands. A Castle Wars standard
     * in hand stays there: wielding anything else drops it, and a carrier that specced dropped it every few ticks.
     */
    fun specials() {
        val spec = player.getAttribute(Gear.SPEC, 0)
        if (spec == 0 || content.minigame.castlewars.CastleWarsGame.carrying(player) != null) return
        if (platform.rl.Seats.driven(player)) return // a seated bot's specials are its policy's
        val main = player.getAttribute(Gear.MAIN, 0)
        val cost = Gear.SPEC_COST[spec] ?: return
        val settings = player.settings
        val victim = player.properties.combatPulse.getVictim() as? Entity
        val wielding = player.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id
        if (wielding == spec && spec != main) {
            if (victim == null || settings.specialEnergy < cost) {
                if (rewear(main, EquipmentContainer.SLOT_WEAPON)) memory.remove("shield")?.let { rewear(it as Int, EquipmentContainer.SLOT_SHIELD) }
                victim?.let { player.attack(it) }
            } else if (!settings.isSpecialToggled) settings.isSpecialToggled = true
            return
        }
        if (victim == null || settings.specialEnergy < cost || settings.isSpecialToggled) return
        if (wielding != spec && !player.inventory.containsItem(Item(spec))) return
        val hurt = victim.skills.lifepoints < victim.skills.maximumLifepoints * 0.6
        // a target its side has called ("spec:for", the brain's to set): the special is kept for it and spent on it at once
        val called = memory["spec:for"]
        if (called != null && called !== victim && !hurt) return
        if (Random.nextInt(if (called === victim) 2 else if (hurt) 3 else 10) != 0) return
        if (wielding != spec) {
            player.equipment.get(EquipmentContainer.SLOT_SHIELD)?.let { if (Gear.twoHanded(spec)) memory["shield"] = it.id }
            // Wield answers true when it refuses too (its message sent): the bar stays off unless the weapon is in hand, or
            // it went on with the main in hand and stayed on
            if (!wield(spec) || player.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id != spec) {
                memory.remove("shield")
                return
            }
        }
        settings.isSpecialToggled = true
        player.attack(victim)
    }

    /** Eats the first of [foods] it carries when hitpoints are under [at] of its most (its competence's threshold). True if it ate. */
    fun eatIfLow(vararg foods: Int, at: Double = profile.competence.eatAt): Boolean {
        if (hp > maxHp * at) return false
        for (id in foods) {
            val slot = player.inventory.getSlot(Item(id))
            if (slot < 0) continue
            val item = player.inventory.get(slot)
            if (InteractionListeners.run(id, IntType.ITEM, "eat", player, item)) return true
        }
        return false
    }

    /** Puts on a carried item through its Wield or Wear option. */
    fun wield(itemId: Int): Boolean {
        val slot = player.inventory.getSlot(Item(itemId))
        if (slot < 0) return false
        val item = player.inventory.get(slot)
        return InteractionListeners.run(itemId, IntType.ITEM, "wield", player, item) || InteractionListeners.run(itemId, IntType.ITEM, "wear", player, item)
    }

    /**
     * Back to a weapon or shield it wore before a special: through Wield, else straight into [slot], as [Gear] dressed it.
     * A bot lacks the quests its kit asks (Monkey Madness for a dragon scimitar), so Wield refused its own main and it
     * held the special's weapon for the rest of the game.
     */
    private fun rewear(id: Int, slot: Int): Boolean {
        if (wield(id) && player.equipment.get(slot)?.id == id) return true
        val at = player.inventory.getSlot(Item(id))
        if (at < 0) return false
        val off = player.equipment.get(slot)
        player.inventory.remove(Item(id), at, true)
        player.equipment.replace(Item(id), slot)
        off?.let { player.inventory.add(it) }
        return true
    }

    /** Walks to a ground item and takes it, as Take does. */
    fun pickUp(item: GroundItem) {
        task = "picking up ${item.name}"
        Route.stop(this)
        // Take, through the content's own handler when it has one (a minigame's table items), else the plain pick-up
        if (InteractionListeners.run(item.id, IntType.GROUNDITEM, "take", player, item)) return
        player.pulseManager.run(object : MovementPulse(player, item, DestinationFlag.ITEM) {
            override fun pulse(): Boolean { PickupHandler.take(player, item); return true }
        })
    }

    /** Clicks [button] on the open interface [iface], as the client's button packet does. */
    fun clickButton(iface: Int, button: Int) = PacketProcessor.enqueue(Packet.IfAction(player, 155, 0, iface, button, -1))

    /** Whether the zone's own rules let the bot attack [target] now (asked quietly, as a check before the click). */
    // (the question an attack itself asks. The zone monitor's own check wants both players flagged as in the Wilderness,
    // which Castle Wars does not do: asked that way, no Castle Wars bot ever attacked anyone.)
    fun canAttack(target: Entity) = target.isActive && target !== player && target.isAttackable(player, CombatStyle.MELEE, false)

    /** Public chat, as a player's typed line: over the head and in the chat box, with the bot icon. */
    fun say(text: String) = player.updateMasks.register(EntityFlag.Chat, ChatMessage(player, text, 0, 0))

    /** Closes whatever a click opened (a dialogue or an interface) the way a player would walk away from it. */
    fun closeInterfaces() {
        if (player.dialogueInterpreter.dialogue != null) player.dialogueInterpreter.close()
        if (player.interfaceManager.isOpened) player.interfaceManager.close()
    }

    fun level(skill: Int) = player.skills.getLevel(skill)

    /** Sets the profile's levels, with combat level and appearance to match. */
    fun applyLevels() {
        for (s in 0 until Skills.NUM_SKILLS) {
            val lv = profile.levels[s] ?: if (s == Skills.HITPOINTS) 10 else 1
            player.skills.setStaticLevel(s, lv)
            player.skills.setLevel(s, lv)
        }
        player.skills.updateCombatLevel()
        player.appearance.sync()
    }
}

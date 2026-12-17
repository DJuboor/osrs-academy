package content.boss.instances

import content.area.trollheim.GodwarsMapzone
import content.boss.sameTeam
import core.api.addDialogueAction
import core.api.clearLogoutListener
import core.api.registerLogoutListener
import core.api.sendDialogueOptions
import core.api.sendMessage
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.interaction.Option
import core.game.system.config.NPCSpawner
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.impl.MultiwayCombatZone
import core.game.world.repository.Repository

/**
 * Private boss instances: every boss room, for a GP cost. The door of each
 * shared boss room asks, as 2014's instance system and OSRS's do: go into the public room, start a private instance for a
 * fee, or join the instance of someone you fight with. An instance is the room's regions copied by the engine's own
 * instancing (DynamicRegion, as platform.rl.PlayArea copies the same rooms for training: the bosses already read their
 * chamber from where they stand), the room's spawns made fresh in it, its multi-combat (and God Wars' altar and
 * killcount) with it, fenced to the room.
 *
 * - The fee is OSRS's where it has one (oldschool.runescape.wiki/w/Instance, read 2026-12-08: King Black Dragon 50,000,
 *   Corporeal Beast 200,000, the God Wars generals 150,000 before Combat Achievement discounts, Giant Mole 25,000), else
 *   the King Black Dragon's 50,000 for a lair boss (the Kalphite Queen, the Dagannoth Kings). It is charged once, when the
 *   instance is made: from the coins carried, else the bank's. Joining and rejoining are free.
 * - Who may join: the owner, and anyone in the owner's team ([sameTeam]: the same clan chat channel, which a Group
 *   Finder group is, or each on the other's friends list) or the team of anyone inside it.
 * - It stands while anyone is in it and [GRACE] ticks after the last one leaves, then ends: its NPCs and floor go.
 * - Loot falls as in the public room. A death is the game's own; the grave stands outside the room's way in
 *   (content.boss.graveOutside). Logging out inside puts the player outside.
 * - The playing agents (residents, co-pilots, RL members) and the scripted bots go through a door without the question:
 *   into the instance of someone of their team when one stands, else the public room, as before ([auto]).
 */
object BossInstances {
    const val COINS = 995
    /** Ticks an empty instance waits for its players before it ends: two minutes at 600 ms. */
    const val GRACE = 200
    /** [GRACE] in this world's seconds. */
    fun closes(): Int = core.tools.ticksToSeconds(GRACE)
    private const val LOGOUT = "boss-instance"

    /** A shared boss room: its key (the Group Finder's and platform.rl.Boss's), the fee and where the fee comes from, the
     *  room's tiles (what is fenced and spawned), where a player stands on entering and where leaving puts them, and the
     *  objects that lead out of it (handled here, since their own handlers read the real room's tiles). */
    class Room(val key: String, val name: String, val fee: Int, val source: String, val rects: List<ZoneBorders>,
               val inside: Location, val outside: Location, val exits: Set<Int> = emptySet()) {
        fun has(l: Location) = rects.any { it.insideBorder(l) }
        val regionX = IntRange(rects.minOf { it.southWestX } shr 6, rects.maxOf { it.northEastX } shr 6)
        val regionY = IntRange(rects.minOf { it.southWestY } shr 6, rects.maxOf { it.northEastY } shr 6)
    }

    private const val OSRS = "OSRS's instance fee"
    private const val LAIR = "the King Black Dragon's fee, for a lair boss OSRS gives no instance"
    private fun r(x1: Int, y1: Int, x2: Int, y2: Int, z: Int) = ZoneBorders(x1, y1, x2, y2, z, true)

    val ROOMS: List<Room> = listOf(
        Room("graardor", "General Graardor", 150_000, OSRS, listOf(r(2864, 5351, 2876, 5369, 2)), Location.create(2866, 5357, 2), Location.create(2862, 5357, 2)),
        Room("zilyana", "Commander Zilyana", 150_000, OSRS, listOf(r(2889, 5258, 2907, 5276, 0)), Location.create(2905, 5265, 0), Location.create(2909, 5265, 0)),
        Room("kreearra", "Kree'arra", 150_000, OSRS, listOf(r(2824, 5296, 2842, 5308, 2)), Location.create(2839, 5298, 2), Location.create(2839, 5294, 2)),
        Room("kril", "K'ril Tsutsaroth", 150_000, OSRS, listOf(r(2918, 5318, 2936, 5331, 2)), Location.create(2925, 5329, 2), Location.create(2925, 5334, 2)),
        Room("kq", "Kalphite Queen", 50_000, LAIR, listOf(r(3456, 9472, 3519, 9535, 0)), Location.create(3508, 9493, 0), Location.create(3509, 9496, 2), setOf(3832)),
        Room("dks", "Dagannoth Kings", 50_000, LAIR, listOf(r(2892, 4435, 2932, 4464, 0)), Location.create(2899, 4450, 0), Location.create(1912, 4367, 0), setOf(10229)),
        Room("kbd", "King Black Dragon", 50_000, OSRS, listOf(r(2256, 4680, 2287, 4711, 0)), Location.create(2272, 4680, 0), Location.create(3067, 10253, 0), setOf(1817)),
        Room("corp", "Corporeal Beast", 200_000, OSRS, listOf(r(2974, 4369, 3007, 4400, 2)), Location.create(2974, 4384, 2), Location.create(2969, 4382, 2), setOf(37929, 38811)),
        Room("mole", "Giant Mole", 25_000, OSRS, listOf(r(1728, 5120, 1791, 5247, 0)), Location.create(1752, 5237, 0), Location.create(2985, 3316, 0), setOf(12230)),
    )

    fun room(key: String): Room = ROOMS.first { it.key == key }

    /** One instance: [room]'s tiles moved by (dx, dy) into [regions], made by [owner] (a username). */
    class Instance(val room: Room, var owner: String, val dx: Int, val dy: Int, val regions: Set<Int>) {
        val admitted = HashSet<String>()
        var empty = 0
        var ended = false
        fun at(l: Location): Location = l.transform(dx, dy, 0)
        /** Whether [l] lies in this instance's copy. */
        fun has(l: Location) = l.regionId in regions
        /** Whether [l] is on the room's floor in this instance. */
        fun inRoom(l: Location) = has(l) && room.has(l.transform(-dx, -dy, 0))
        fun players(): List<Player> = Repository.players.filter { it.isActive && has(it.location) }
    }

    val live = ArrayList<Instance>()

    /** The instance [p] stands in, or null. */
    fun of(p: Player): Instance? = of(p.location)
    fun of(l: Location?): Instance? = l?.let { at -> live.firstOrNull { !it.ended && it.has(at) } }

    /** Whether [p] may go into [inst]: its owner, a player who was in it, or a team-mate of its owner or of anyone in it. */
    fun mayJoin(p: Player, inst: Instance): Boolean {
        if (inst.ended) return false
        if (p.username == inst.owner || p.username in inst.admitted) return true
        val owner = Repository.getPlayerByName(inst.owner)
        return (owner != null && sameTeam(owner, p)) || inst.players().any { sameTeam(it, p) }
    }

    /** The instances of [room] [p] may go into, theirs first. */
    fun joinable(p: Player, room: Room): List<Instance> = live.filter { it.room === room && mayJoin(p, it) }.sortedBy { if (it.owner == p.username) 0 else 1 }

    /** Whether [p] goes through a boss door without the question: a playing agent or a scripted bot ([auto]). A
     *  player's own AI (platform.agent.PlayerMcp) is asked, as its player would be: it may pay for an instance; one whose
     *  character is in a `fight` session goes through as an agent, since the fight service walks it in and answers nothing. */
    fun automatic(p: Player): Boolean = p.isArtificial || platform.agent.Fights.running(p.username) ||
        (platform.agent.Agents.get(p.username) != null && !platform.agent.PlayerMcp.plays(p.username))

    /** Where an agent or bot at [room]'s door goes: its team's instance when one stands, else null (the public room). */
    fun auto(p: Player, room: Room): Instance? = joinable(p, room).firstOrNull()

    /**
     * [p] at [room]'s door (its own checks passed): the question, or for an agent or bot its [auto] way. [public] takes
     * them into the public room as the door always has; [pass] is what the door takes for any way in (God Wars' killcount),
     * done on the way into an instance.
     */
    fun door(p: Player, room: Room, pass: () -> Unit = {}, public: () -> Unit) {
        if (platform.live.Update.refuse(p, "boss fights")) return
        if (automatic(p)) {
            val inst = auto(p, room)
            if (inst == null) public() else { pass(); enter(p, inst) }
            return
        }
        ask(p, room, pass, public)
    }

    /**
     * [p] at the lever of [room] that has its own option for an instance (the King Black Dragon's Private, as OSRS's
     * lever has; its Pull goes into the public lair at once, as 2009's did, under the poison spiders' bites, which close
     * any dialogue as the source game's hits do): the question without the public room.
     */
    fun privately(p: Player, room: Room, pass: () -> Unit = {}) {
        if (platform.live.Update.refuse(p, "boss fights")) return
        ask(p, room, pass, null)
    }

    /** The door's question: the public room (when [public] is given), a new instance, the instances [p] may join, stay out. */
    private fun ask(p: Player, room: Room, pass: () -> Unit, public: (() -> Unit)?) {
        val joins = joinable(p, room).take(2)
        val first = if (public != null) 0 else 1
        val options = listOf("Go into the public room.", "Start a private instance (${"%,d".format(room.fee)} coins).").drop(first) +
            joins.map { if (it.owner == p.username) "Rejoin your instance." else "Join ${core.tools.StringUtils.formatDisplayName(it.owner)}'s instance." } +
            "Stay out."
        sendDialogueOptions(p, room.name, *options.toTypedArray())
        addDialogueAction(p) { pl, button ->
            when (val i = button - 2 + first) {
                0 -> public?.invoke()
                1 -> if (open(pl, room) != null) pass()
                in 2 until 2 + joins.size -> if (join(pl, joins[i - 2])) pass()
            }
        }
    }

    /** Takes [fee] coins from [p]: carried, else banked. False, with a message, when neither holds it. */
    fun charge(p: Player, fee: Int): Boolean {
        if (fee <= 0) return true
        val coins = Item(COINS, fee)
        if (p.inventory.getAmount(COINS) >= fee && p.inventory.remove(coins)) return true
        if (p.bank.getAmount(COINS) >= fee && p.bank.remove(coins)) { p.bank.update(); return true }
        sendMessage(p, "An instance costs ${"%,d".format(fee)} coins, carried or in your bank.")
        return false
    }

    /** A new instance of [room] for [p] (game thread), the fee charged, [p] put in; null when they cannot pay. */
    fun open(p: Player, room: Room): Instance? {
        if (!charge(p, room.fee)) return null
        val inst = make(room, p.username)
        sendMessage(p, "You pay ${"%,d".format(room.fee)} coins for a private instance of ${room.name}.")
        enter(p, inst)
        return inst
    }

    /** [p] into [inst] if they may; false (and why) when not. */
    fun join(p: Player, inst: Instance): Boolean {
        if (!mayJoin(p, inst)) { sendMessage(p, "That instance has ended or is not open to you."); return false }
        enter(p, inst)
        return true
    }

    /** [room] copied for [owner] (game thread): its regions, its spawns made fresh, its zones. */
    fun make(room: Room, owner: String): Instance {
        val x0 = room.regionX.first shl 6; val y0 = room.regionY.first shl 6
        val copies = DynamicRegion.create(ZoneBorders(x0, y0, (room.regionX.last + 1) shl 6, (room.regionY.last + 1) shl 6))
        // kept loaded while the instance lives (as PlayArea's copies): an unviewed region unloads after 50 ticks and takes
        // a copy's NPCs with it, so a team-mate joining after the buyer died would find an empty room;
        // [end] releases them with force
        for (r in copies) r.isPermanent = true
        val base = copies.minByOrNull { it.x * 4096 + it.y }!!
        val inst = Instance(room, owner, (base.x shl 6) - x0, (base.y shl 6) - y0, copies.map { it.id }.toSet())
        // the engine's copy brings the source's NPCs along as they stand (the public boss among them): they go, and the
        // room's spawns are made fresh (a God Wars boss makes its bodyguards itself)
        for (n in Repository.npcs.toTypedArray()) if (n.location.regionId in inst.regions) remove(n)
        zones(inst)
        for (s in spawnList) if (room.has(s.location)) NPCSpawner.Spawn(s.id, inst.at(s.location), s.walks, s.direction).spawn()
        live.add(inst)
        pulse()
        return inst
    }

    private val spawnList: List<NPCSpawner.Spawn> by lazy { NPCSpawner.spawns() }

    /** [inst]'s zones: its fence and exits ([Fence]), and from the source the multi-combat and God Wars' own (altar,
     *  killcount) on the room's tiles. */
    private fun zones(inst: Instance) {
        if (!fenced) { ZoneBuilder.configure(Fence); fenced = true }
        for (id in inst.regions) Fence.registerRegion(id)
        for (r in inst.room.rects) {
            val shifted = ZoneBorders(r.southWestX + inst.dx, r.southWestY + inst.dy, r.northEastX + inst.dx, r.northEastY + inst.dy, r.plane, true)
            val src = RegionManager.forId(Location.create(r.southWestX, r.southWestY, r.plane).regionId)
            for (rz in src.regionZones.toList()) {
                val z = rz.zone
                if (z === MultiwayCombatZone.getInstance() && rz.borders.insideBorder(r.southWestX, r.southWestY, r.plane) && rz.borders.insideBorder(r.northEastX, r.northEastY, r.plane)) z.register(shifted)
                else if (z is GodwarsMapzone) z.register(shifted)
            }
        }
    }

    private var fenced = false

    /** [p] into [inst] at the room's way in (game thread): admitted for good, and put outside should they log out there. */
    fun enter(p: Player, inst: Instance) {
        inst.admitted.add(p.username)
        inst.empty = 0
        registerLogoutListener(p, LOGOUT) { pl -> pl.location = inst.room.outside }
        core.api.teleport(p, inst.at(inst.room.inside))
    }

    /** [p] out of the instance they stand in, to its room's outside. */
    fun leave(p: Player) {
        val inst = of(p) ?: return
        clearLogoutListener(p, LOGOUT)
        core.api.teleport(p, inst.room.outside)
    }

    /** Once a tick (game thread): an instance empty for [GRACE] ticks ends. */
    fun tick() {
        for (inst in live.toList()) {
            if (inst.players().isNotEmpty()) inst.empty = 0
            else if (++inst.empty >= GRACE) end(inst)
        }
    }

    private var pulsing = false
    private fun pulse() {
        if (pulsing) return
        pulsing = true
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                tick()
                if (live.isEmpty()) { pulsing = false; return true }
                return false
            }
        })
    }

    /** [inst] gone (game thread): anyone still in it put outside, its NPCs and floor items removed, its copies freed. */
    fun end(inst: Instance) {
        if (inst.ended) return
        inst.ended = true
        live.remove(inst)
        for (p in inst.players()) { clearLogoutListener(p, LOGOUT); p.location = inst.room.outside; p.properties.teleportLocation = inst.room.outside }
        for (n in Repository.npcs.toTypedArray()) if (n.location.regionId in inst.regions) remove(n)
        for (id in inst.regions) (RegionManager.regionCache[id] as? DynamicRegion)?.release()
    }

    private fun remove(n: NPC) { n.isRespawn = false; n.clear(); Repository.npcs.remove(n); Repository.removeRenderableNPC(n) }

    /** Every instance's region: no player steps off the room's floor, and the room's exits lead out to its outside. */
    object Fence : MapZone("boss instance", true) {
        override fun configure() {}
        override fun move(e: Entity, from: Location, to: Location): Boolean {
            if (e !is Player) return true
            val inst = of(to) ?: return true
            return inst.inRoom(to) || !inst.inRoom(from)
        }
        override fun interact(e: Entity, target: Node, option: Option): Boolean {
            if (e !is Player || target !is Scenery) return false
            val inst = of(e) ?: return false
            if (target.id !in inst.room.exits) return false
            BossInstances.leave(e)
            return true
        }
        override fun leave(e: Entity, logout: Boolean): Boolean {
            if (e is Player && !logout && of(e.properties.teleportLocation ?: e.location) == null) {
                clearLogoutListener(e, LOGOUT)
                // a death or a teleport out: what lies in the copy goes with it
                for (g in platform.agent.Fights.lying(e)) if (of(g.location) != null)
                    sendMessage(e, "<col=ff0000>Your ${g.name} lies on the floor of your instance, which closes ${closes()} seconds after the last player leaves. Rejoining is free.</col>")
            }
            return true
        }
    }
}

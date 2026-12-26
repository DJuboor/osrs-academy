package platform.relay

import content.area.falador.PartyChest
import content.system.groupironman.GroupIronman
import core.ServerStore
import core.game.ge.GrandExchange
import core.game.ge.GrandExchangeOffer
import core.game.node.entity.combat.graves.GraveController
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.repository.Repository
import org.json.simple.JSONObject
import platform.bots.minigames.pestcontrol.Lander
import java.util.IdentityHashMap

/**
 * What the world's players share, on its way from one server to the next ([Crossing]): the server store, the groups, the
 * exchange's waiting offers, graves, items on the ground, when each of the Void Knights' landers sails, the party chest, and where each NPC stands. All of it goes at the first move, but for the graves and
 * ground items of those who stay a little longer: they go with their owner. What goes is taken away here, so nothing can be
 * picked up on both.
 */
object Common {
    /** What the store last sent held: a key changed since goes with the next who leave. */
    private val sent = HashMap<String, HashMap<String, String>>()
    private const val GRAVES = "active-graves"

    /** The whole store, as the next server boots with it. */
    fun stores() = JSONObject(ServerStore.fileMap.filterKeys { it != GRAVES }.mapValues { JSONObject(it.value) })
    fun stores(from: JSONObject) = from.forEach { (name, data) -> ServerStore.getArchive(name as String).let { it.clear(); it.putAll(data as JSONObject) } }

    fun pack(stay: List<Player>): JSONObject {
        val o = JSONObject()
        this.uids = stay.associate { it.name to it.details.uid }
        val uids = this.uids.values.toSet()
        val lying = java.util.Collections.newSetFromMap(IdentityHashMap<GroundItem, Boolean>()) // a grave's go with the grave
        GraveController.activeGraves.values.forEach { lying += it.getItems() }
        o["stores"] = stores().also { all -> all.forEach { (name, data) -> sent[name as String] = texts(data as JSONObject) } }
        o["groups"] = GroupIronman.render()
        o["offers"] = GrandExchange.pendingOffers.map { if (it.uid == 0L) it.writeNew(); it.uid }
        o["graves"] = graves { it !in uids }
        o["ground"] = ground { it.dropperUid !in uids && it !in lying }
        o["npcs"] = standing()
        o["landers"] = Lander.values().map { it.activity?.ticksToDeparture() }
        o["party"] = PartyChest.pack()
        return o
    }
    fun standing(): List<List<Int>> = Repository.npcs.filterNotNull().mapNotNull(::stands)

    private fun texts(data: JSONObject): HashMap<String, String> = HashMap<String, String>().also { out -> data.forEach { (k, v) -> out[k.toString()] = org.json.simple.JSONValue.toJSONString(v) } }

    /** What goes with [players]: their graves and what they dropped, and what the store has got since. */
    fun of(players: List<Player>): JSONObject = by(players.map { it.details.uid }.toSet())
    private var uids = emptyMap<String, Int>()
    fun named(names: List<String>): JSONObject = by(names.mapNotNull { n -> uids[n] }.toSet())
    private fun by(who: Set<Int>): JSONObject {
        uids = uids + Repository.players.filter { it != null && !it.isArtificial }.associate { it.name to it.details.uid }
        val o = JSONObject()
        o["graves"] = graves { it in who }
        o["ground"] = ground { it.dropperUid in who }
        o["changed"] = JSONObject().also { all ->
            for ((name, data) in ServerStore.fileMap) {
                if (name == GRAVES) continue
                val now = texts(data); val was: Map<String, String> = sent.put(name, now) ?: HashMap()
                val keys = now.keys.filter { was[it] != now[it] }
                if (keys.isNotEmpty()) all[name] = JSONObject(keys.associateWith { data[it] })
            }
        }
        return o
    }
    fun gone(players: List<Player>) { uids = uids - players.map { it.name }.toSet() }

    /** [done]: called as each part is in place, by its name. */
    fun unpack(o: JSONObject, done: (String) -> Unit = {}) {
        stores(o["stores"] as JSONObject); done("stores")
        GroupIronman.load(o["groups"] as String); done("groups")
        (o["offers"] as List<*>).forEach { uid -> GrandExchange.pendingOffers.addLast(GrandExchangeOffer().also { it.uid = (uid as Number).toLong() }) }
        done("offers")
        lay(o); done("ground")
        place(o["npcs"] as List<*>); done("npcs")
        (o["landers"] as? List<*>)?.zip(Lander.values()) { left, l -> left?.let { l.activity?.sailsIn(int(it)) } }
        (o["party"] as? JSONObject)?.let(PartyChest::unpack)
    }

    /** Each NPC stands where it stood there. */
    fun place(npcs: List<*>) {
        val spawned = Repository.npcs.filterNotNull().groupByTo(HashMap()) { spawn(it) }
        for (v in npcs) {
            val n = (v as List<*>).map(::int)
            val npc = spawned[n.subList(0, 4)]?.removeFirstOrNull() ?: continue
            val to = Location.create(n[4], n[5], n[6])
            if (npc.location != to) { val was = npc.location; npc.location = to; RegionManager.move(npc, was, to); npc.walkingQueue.reset() }
            if (n[7] < npc.skills.maximumLifepoints) npc.skills.setLifepoints(n[7])
        }
    }

    fun add(o: JSONObject) {
        lay(o)
        (o["changed"] as JSONObject).forEach { (name, keys) -> ServerStore.getArchive(name as String).putAll(keys as JSONObject) }
    }

    private fun lay(o: JSONObject) {
        val graves = o["graves"] as JSONObject
        if (graves.isNotEmpty()) {
            val archive = ServerStore.getArchive(GRAVES)
            archive.clear(); archive.putAll(graves)
            GraveController.deserializeFromServerStore()
        }
        for (v in o["ground"] as List<*>) {
            val g = v as List<*>; val n = g.subList(0, 8).map(::int)
            GroundItemManager.create(GroundItem(Item(n[0], n[1], n[2]), Location.create(n[3], n[4], n[5]), n[6], GameWorld.ticks + n[7]).also { it.isRemainPrivate = g[8] == true; it.belongings = g.getOrNull(9) == true })
        }
    }

    /** The graves whose owner [which] takes, no more here. */
    private fun graves(which: (Int) -> Boolean): JSONObject {
        GraveController.serializeToServerStore()
        val out = JSONObject(ServerStore.getArchive(GRAVES).filterKeys { which(it.toString().toInt()) })
        for (uid in out.keys.map { it.toString().toInt() }) {
            GraveController.fallen.remove(uid)?.let { (_, items) -> GraveController.lying(items).forEach { GroundItemManager.destroy(it) } }
            GraveController.activeGraves.remove(uid)?.let { g -> g.getItems().forEach { GroundItemManager.destroy(it) }; g.clear() }
        }
        return out
    }

    /** The plain items on the ground [which] takes, no more here: a spawn is the next boot's own, a kind with rules its maker's. */
    private fun ground(which: (GroundItem) -> Boolean): List<List<Any?>> = GroundItemManager.getItems().toList().mapNotNull { g ->
        val left = g.decayTime - GameWorld.ticks
        if (g.javaClass != GroundItem::class.java || g.isAutoSpawn || g.isRemoved || left <= 0 || g.location.region is DynamicRegion || !which(g)) return@mapNotNull null
        GroundItemManager.destroy(g)
        listOf(g.id, g.amount, g.charge, g.location.x, g.location.y, g.location.z, g.dropperUid, left, g.isRemainPrivate, g.belongings)
    }

    private fun spawn(n: NPC): List<Int>? = n.properties.spawnLocation?.let { listOf(n.originalId, it.x, it.y, it.z) }
    /** An NPC a boot makes again, by its id and its spawn: where it stands and its hitpoints. */
    private fun stands(n: NPC): List<Int>? {
        if (!n.isActive || n.skills.lifepoints < 1 || n.id != n.originalId || n.location.region is DynamicRegion) return null
        return spawn(n)?.plus(listOf(n.location.x, n.location.y, n.location.z, n.skills.lifepoints))
    }
    private fun int(v: Any?) = (v as Number).toInt()
}

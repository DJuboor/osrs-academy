package platform.relay

import PitCollapse
import content.area.burthorpe.CyclopesRoom
import content.area.gnomestronghold.AluftGianneSnrDialogue
import content.item.AmmoMouldOnFurnace
import content.skill.RichPickings
import content.skill.herblore.GenericPotion
import content.skill.herblore.Overload
import content.skill.prayer.AncientCurses
import content.skill.summoning.SummoningCreator
import core.api.log
import core.game.interaction.IntType
import core.game.interaction.Interaction
import core.game.interaction.InteractionListeners
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Constructed
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.Log
import org.json.simple.JSONObject
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

/**
 * What a player is in the middle of that goes to the next server with them ([Passage]), as it can last as long as they like and
 * nothing of it is half done between two ticks: a tree chopped or a spot fished, potions mixed or bars smelted from a stack of
 * notes, a dream that heals, a job or a trap with its own time, a curse's boost. Each is written as plain values and goes on there at the same tick;
 * one the next build can't make again (a class or a field it does not have, a tree that is none there) ends as if they had
 * walked off, before its next product and what that takes.
 */
internal object Doing {
    /** Whether the server they go to makes these again: one that does says so ([Crossing]), and to another nobody goes in the middle of one. */
    @Volatile @JvmField var known = true

    // ---- a pulse: making things, and a few the world runs for one player ----

    /** The world's own pulses for one player that go with them; [MAKING]: where those for making things are, one a player at a time. */
    private val TIMED = setOf<Class<*>>(AluftGianneSnrDialogue.GnomeRestaurantPulse::class.java, PitCollapse::class.java)
    private const val MAKING = "content.skill."
    private val MORE_MAKING = setOf<Class<*>>(AmmoMouldOnFurnace.Cannonballs::class.java)
    /** What such a pulse may hold that is itself but plain values. */
    private val KINDS = setOf<Class<*>>(GenericPotion::class.java, SummoningCreator.SummoningNode::class.java)

    private val unsafe: sun.misc.Unsafe = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").let { it.isAccessible = true; it.get(null) as sun.misc.Unsafe }
    private val FIELDS = ConcurrentHashMap<Class<*>, List<Field>>()
    private fun fields(c: Class<*>): List<Field> = FIELDS.computeIfAbsent(c) {
        generateSequence(c) { it.superclass }.takeWhile { it != Any::class.java }.flatMap { it.declaredFields.toList() }.filter { !Modifier.isStatic(it.modifiers) && it.name != "rolls" }.onEach { it.isAccessible = true }.toList()
    }
    private fun key(f: Field) = "${f.declaringClass.simpleName}.${f.name}"

    /** [pulse], which has [p] in hand, written down; null: it does not go along. */
    fun pulse(p: Player, pulse: Pulse): JSONObject? {
        val making = (pulse.javaClass.name.startsWith(MAKING) || pulse.javaClass in MORE_MAKING) && pulse === p.pulseManager.current && p.pulseManager.isStandard(pulse)
        if (!known || !making && pulse.javaClass !in TIMED || pulse.javaClass.isAnonymousClass || pulse.rolls != null) return null
        return thing(p, pulse, true) as JSONObject?
    }

    /** [v] as text, or as its class and its fields; null for what is neither. */
    private fun thing(p: Player, v: Any?, whole: Boolean = false): Any? = when {
        v === p -> "P:"
        v is Item && v.javaClass == Item::class.java -> "t:${v.id},${v.amount},${v.charge},${v.slot}"
        v is Scenery -> if (v is Constructed || !v.isActive) null else "S:${v.id},${v.location.x},${v.location.y},${v.location.z}" // one somebody made here is none there
        v is Enum<*> -> "E:${v.declaringClass.name}:${v.name}"
        v is Array<*> -> v.map { thing(p, it) ?: return null }.let { JSONObject(mapOf("of" to v.javaClass.componentType.name, "all" to it)) }
        whole || v != null && v.javaClass in KINDS -> JSONObject(mapOf("class" to v!!.javaClass.name, "fields" to JSONObject(fields(v.javaClass).associate { key(it) to (thing(p, it.get(v)) ?: return null) })))
        else -> Passage.text(v)
    }

    private fun made(p: Player, o: Any?): Any? {
        if (o is JSONObject) {
            (o["all"] as? List<*>)?.let { all -> return (java.lang.reflect.Array.newInstance(Class.forName(o["of"] as String), all.size) as Array<Any?>).also { a -> all.forEachIndexed { i, v -> a[i] = made(p, v) } } }
            val c = Class.forName(o["class"] as String); val from = o["fields"] as Map<*, *>
            check(fields(c).mapTo(HashSet()) { key(it) } == from.keys) { "it has other fields here" }
            return unsafe.allocateInstance(c).also { v -> fields(c).forEach { f -> f.set(v, made(p, from[key(f)])) } }
        }
        val s = (o as String).substring(2)
        fun ints() = s.split(",").map { it.toInt() }
        return when (o[0]) {
            'P' -> p
            't' -> ints().let { (id, n, charge, slot) -> Item(id, n, charge).also { i -> i.index = slot } }
            'S' -> ints().let { (id, x, y, z) -> scenery(id, Location.create(x, y, z)) ?: throw IllegalStateException("no $id at $x,$y,$z") }
            'E' -> s.split(":").let { (kind, name) -> Class.forName(kind).enumConstants.first { (it as Enum<*>).name == name } }
            else -> Passage.value(o)
        }
    }
    private fun scenery(id: Int, at: Location): Scenery? = RegionManager.getObject(at)?.takeIf { it.id == id && it.isActive }

    /** Goes on with [o] ([pulse]): it does not start again, it is at the tick it was at. */
    private fun goOn(p: Player, o: JSONObject) {
        val pulse = made(p, o) as Pulse
        if (pulse.javaClass in TIMED) GameWorld.Pulser.submit(pulse) else p.pulseManager.goOn(pulse)
    }

    // ---- a script: gathering, and making things ----

    /** What [p] is at in a script, or null: what scripts they have, if any, do not go along. */
    fun script(p: Player): JSONObject? = if (!known) null else gathering(p) ?: making(p)

    /** The tree, rock or spot, and how far on. */
    private fun gathering(p: Player): JSONObject? {
        val (target, script) = p.scripts.gathering() ?: return null
        val option = p.getAttribute<String?>("interact:option", null) ?: return null
        if (target !is NPC && (target !is Scenery || target is Constructed)) return null
        if (InteractionListeners.interaction(target.id, type(target is NPC), option)?.handler !== script.execution) return null
        return JSONObject(mapOf("npc" to (target is NPC), "id" to target.id, "at" to Passage.text(target.location), "option" to option, "from" to Passage.text(p.scripts.targetDestination), "state" to script.state, "next" to script.nextExecution))
    }
    private fun type(npc: Boolean) = if (npc) IntType.NPC else IntType.SCENERY

    private fun gather(p: Player, o: JSONObject) {
        val id = int(o["id"]); val npc = o["npc"] == true; val at = Passage.value(o["at"] as String) as Location
        val target: Node = (if (npc) RegionManager.getLocalNPCs(at, 0).firstOrNull { it.id == id } else scenery(id, at)) ?: throw IllegalStateException("no $id at $at")
        val i = InteractionListeners.interaction(id, type(npc), o["option"] as String) ?: throw IllegalStateException("nothing to ${o["option"]} here")
        p.scripts.goOn(target, Interaction(i.handler, i.distance, i.persist).also { it.state = int(o["state"]); it.nextExecution = int(o["next"]) }, Passage.value(o["from"] as String) as Location)
    }

    /** What queued their script ([QueuedScript.maker]) and how far on it is; one with two scripts keeps its own count. */
    private fun making(p: Player): JSONObject? {
        val now = p.scripts.making().ifEmpty { return null }
        val maker = now[0].maker!!
        if (!maker.javaClass.name.startsWith(MAKING)) return null
        val o = thing(p, maker, true) as JSONObject? ?: return null
        return JSONObject(mapOf("maker" to o) + if (now.size == 1) mapOf("state" to now[0].state, "next" to now[0].nextExecution) else emptyMap())
    }

    private fun make(p: Player, o: JSONObject) {
        val maker = made(p, o["maker"])!!
        maker.javaClass.getDeclaredMethod("invoke").also { it.isAccessible = true }.invoke(maker)
        if ("state" in o) p.scripts.making().first { it.maker === maker }.let { it.state = int(o["state"]); it.nextExecution = int(o["next"]) }
    }

    // ---- what a logout would end ----

    /** What a logout ends and a move does not, each set again there by who set it. */
    private val AGAIN: Map<String, (Player) -> Unit> = mapOf("cyclopes" to CyclopesRoom::enter, Overload.TIMER to Overload::endsAtLogout)
    /** The first of [p]'s that a move would end too. */
    fun ends(p: Player): String? = p.logoutListeners.keys.firstOrNull { (it !in AGAIN || !known) && !(it == RichPickings.LOGOUT && RichPickings.active(p) == null) }

    /** Whether a curse of [p]'s has a boost or a drain running. */
    fun cursed(p: Player) = p.getAttribute<AncientCurses.CurseState?>(AncientCurses.ATTR_STATE, null)?.let { c -> c.boost.any { it != 0 } || c.drain.values.any { it != 0 } } == true

    // ---- all of it ----

    /** [pulses]: those of [p] that go along ([pulse]). */
    fun pack(p: Player, pulses: List<Pulse>): JSONObject = JSONObject().also { o ->
        o["pulses"] = pulses.filter { it.isRunning }.mapNotNull { pulse(p, it) }
        script(p)?.let { o["script"] = it }
        o["ends"] = p.logoutListeners.keys.filter { it in AGAIN }
        p.getAttribute<AncientCurses.CurseState?>(AncientCurses.ATTR_STATE, null)?.let { c -> o["curses"] = listOf(Passage.text(c.boost)) + listOf(c.drain, c.renewed).map { m -> JSONObject(m.mapKeys { it.key.toString() }) } }
    }

    @Suppress("UNCHECKED_CAST")
    fun goOnAll(p: Player, o: JSONObject) {
        fun each(what: String, go: () -> Unit) = try { go() } catch (e: Exception) { log(Doing::class.java, Log.WARN, "${p.name}: $what ends here: $e") }
        (o["ends"] as List<String>).forEach { k -> AGAIN[k]?.let { each(k) { it(p) } } }
        (o["curses"] as? List<*>)?.let { (boost, drain, renewed) -> each("a curse") {
            val c = AncientCurses.state(p)
            (Passage.value(boost as String) as IntArray).let { it.copyInto(c.boost, 0, 0, minOf(it.size, c.boost.size)) }
            for ((to, from) in listOf(c.drain to drain, c.renewed to renewed)) { to.clear(); (from as Map<String, Number>).forEach { (k, v) -> to[k.toLong()] = v.toInt() } }
        } }
        (o["script"] as? JSONObject)?.let { each("${it["option"] ?: (it["maker"] as JSONObject)["class"]}") { if ("maker" in it) make(p, it) else gather(p, it) } }
        for (v in o["pulses"] as List<JSONObject>) each(v["class"].toString()) { goOn(p, v) }
    }

    private fun int(v: Any?) = (v as Number).toInt()
}

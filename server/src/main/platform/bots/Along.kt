package platform.bots

import content.bots.Adventurer
import content.bots.GreenDragonKiller
import core.api.log
import core.game.bots.AIPlayer
import core.game.bots.AIRepository
import core.game.bots.GeneralBotCreator
import core.game.bots.Script
import core.game.bots.ScriptAPI
import core.game.container.Container
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.ImmerseWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.tools.Log
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import platform.bots.minigames.Arm
import platform.bots.minigames.Arms
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Pvp
import platform.bots.world.WorldBots
import platform.relay.Passage
import java.lang.reflect.Modifier

/**
 * The world's bots on their way to the server after this one (platform.relay.Crossing): someone who plays on through an update
 * has the same people about them, each where it stood, under the number their client holds it by, going on with what it did.
 * - `residents`: the towns' (WorldBots).
 * - `crowds`: each minigame's, by its key, but for those in a game ([PopulationController.inGame]): that game ends on this
 *   server with its bots, and the next one's own play on in theirs, out of the lobby's sight.
 * - `walkers`: the scripted ones (core.game.world.ImmerseWorld): the adventurers, the gatherers, the thieves.
 * They go twice: ahead of the players, when the next server makes them, and with the world, when each only takes its last
 * step there. A kind the other build does not send, or does not know, keeps those its own server has.
 */
object Along {
    fun written(): Array<Pair<String, Any?>> = arrayOf("residents" to WorldBots.written(),
        "crowds" to JSONObject(crowds().associate { it.key to it.written() }), "walkers" to walkers().map(::written), "adventurers" to ImmerseWorld.toCome)

    private fun crowds() = MinigameBots.controllers.filter { it !== WorldBots }

    /** Those of [m] ([written]) are this server's, in place of those it began with. */
    @Suppress("UNCHECKED_CAST")
    fun carryOn(m: JSONObject) {
        val residents = (m["residents"] as? List<JSONObject>)?.takeIf { it.isNotEmpty() }
        val crowds = m["crowds"] as? Map<String, List<JSONObject>> ?: emptyMap()
        val walkers = (m["walkers"] as? List<JSONObject>).orEmpty()
        val come = if (!MinigameBots.enabled) emptyList() else
            MinigameBots.controllers.mapNotNull { c -> (if (c === WorldBots) residents else crowds[c.key])?.let { c to it } }
        val kinds = HashMap<Any?, PopulationController?>() // each one's name, and whose bot it is there
        walkers.forEach { kinds[it["name"]] = null }; for ((c, l) in come) l.forEach { kinds[it["name"]] = c }
        for (c in MinigameBots.controllers) for (b in c.bots.toList()) if (b.name in kinds && kinds[b.name] !== c) c.despawn(b) // one of this server's own by the same name
        val numbers = ArrayList<Pair<Player, JSONObject>>()
        if (walkers.isNotEmpty() && ImmerseWorld.on) numbers += walk(walkers, (m["adventurers"] as? Number)?.toInt() ?: 0)
        for ((c, l) in come) numbers += try { c.comeAlong(l) } catch (e: Exception) { MinigameBots.failed(c.key, e); continue }
        for ((p, o) in numbers) (o["index"] as? Number)?.toInt()?.let { i ->
            if (Repository.players[i]?.isArtificial != false) Repository.players.exchange(p, i) // a player keeps theirs
        }
    }

    // ---- what everyone of them has ----

    private fun int(v: Any?) = (v as Number).toInt()
    private fun ints(v: Any?) = (v as List<*>).map(::int)
    private fun items(c: Container) = c.toArray().withIndex().filter { it.value != null }.map { (slot, i) -> listOf(slot, i.id, i.amount) }

    /** How [p] looks, stands and walks, and what is on it, into [o]. */
    fun body(p: Player, o: JSONObject) {
        val l = p.location
        o["index"] = p.index; o["at"] = listOf(l.x, l.y, l.z); o["faces"] = p.direction.ordinal
        PlayerSaver(p).saveAppearance(o)
        o["worn"] = items(p.equipment); o["carried"] = items(p.inventory)
        o["spawn"] = p.properties.spawnLocation?.let { listOf(it.x, it.y, it.z) }
        o["life"] = p.skills.lifepoints; o["runs"] = p.settings.isRunToggled; o["book"] = p.spellBookManager.spellBook
        o["walk"] = Passage.walk(p); o["path"] = Passage.fields(p.walkingQueue)
        o["attributes"] = JSONObject().also { a -> p.attributes.forEach { (k, v) -> if (v != null) Passage.text(v)?.let { a[k] = it } } }
        o["arms"] = Arms.of(p).values.map { a -> listOf(a.style.name, a.weapon, a.worn.map { listOf(it.key, it.value) }) }
    }

    /** [p] looks, stands and walks as [o] ([body]) says. */
    @Suppress("UNCHECKED_CAST")
    fun wear(p: Player, o: JSONObject) {
        put(p.equipment, o["worn"]); put(p.inventory, o["carried"])
        p.appearance.parse(o["appearance"] as JSONObject)
        p.appearance.sync()
        val (x, y, z) = ints(o["at"])
        val was = p.location; val at = Location.create(x, y, z)
        p.pulseManager.clear(); p.walkingQueue.reset()
        if (was != at) { p.location = at; RegionManager.move(p, was, at); p.playerFlags.lastSceneGraph = at }
        p.direction = Direction.values()[int(o["faces"])]
        (o["spawn"] as? List<*>)?.let { val (sx, sy, sz) = ints(it); p.properties.spawnLocation = Location.create(sx, sy, sz) }
        (o["life"] as? Number)?.let { p.skills.lifepoints = it.toInt() }
        (o["runs"] as? Boolean)?.let { p.settings.isRunToggled = it }
        (o["book"] as? Number)?.let { b -> SpellBook.forInterface(b.toInt())?.let { p.spellBookManager.setSpellBook(it) } }
        (o["attributes"] as? Map<String, String>)?.forEach { (k, v) -> p.attributes[k] = Passage.value(v) }
        (o["arms"] as? List<List<*>>)?.takeIf { it.isNotEmpty() }?.let { l ->
            p.setAttribute(Arms.KEY, l.mapNotNull { (style, weapon, worn) -> Pvp.Style.values().firstOrNull { it.name == style }?.let { s ->
                s to Arm(s, int(weapon), (worn as List<*>).associateTo(HashMap()) { ints(it).let { (slot, id) -> slot to id } }) } }.toMap(LinkedHashMap()))
        }
        (o["path"] as? Map<*, *>)?.let { Passage.fill(p.walkingQueue, it) }
        (o["walk"] as? List<*>)?.let { Passage.walkOn(p, it) }
        p.updateMasks.reset(); p.properties.isTeleporting = false
    }

    private fun put(c: Container, from: Any?) {
        val there = (from as List<*>).associate { ints(it).let { (slot, id, n) -> slot to (id to n) } }
        for (slot in 0 until c.capacity()) {
            val now = c.get(slot); val to = there[slot]
            if (now?.id != to?.first || now?.amount != to?.second) c.replace(to?.let { Item(it.first, it.second) }, slot)
        }
    }

    /** What of [bot]'s memory is plain: the rest it decides anew. */
    fun memory(bot: MinigameBot) = JSONObject().also { o -> bot.memory.forEach { (k, v) -> if (v != null) text(v)?.let { o[k] = it } } }

    /** [Passage.text], and what a memory holds beside: one of a kind, and lines to say. */
    fun text(v: Any?): String? = Passage.text(v) ?: when (v) {
        is Enum<*> -> "E:${v.declaringClass.name}:${v.name}"
        is List<*> -> if (v.isNotEmpty() && v.all { it is String }) "W:" + JSONArray().also { a -> v.forEach { a.add(it) } }.toJSONString() else null
        else -> null
    }

    /** What [text] wrote; null for a kind this build does not have. */
    fun value(t: String): Any? = when (t[0]) {
        'E' -> t.substring(2).split(":").let { (kind, name) -> try { Class.forName(kind).enumConstants?.firstOrNull { (it as Enum<*>).name == name } } catch (e: ClassNotFoundException) { null } }
        'W' -> (org.json.simple.JSONValue.parse(t.substring(2)) as List<*>).map { it as String }
        else -> Passage.value(t)
    }

    // ---- the scripted ones ----

    private fun walkers(): List<GeneralBotCreator.BotScriptPulse> = GameWorld.Pulser.currentPulses.filterIsInstance<GeneralBotCreator.BotScriptPulse>()
        .filter { it.isRunning && it.botScript.running && it.botScript.bot is AIPlayer && it.botScript.bot.isActive && it.botScript.javaClass.name.startsWith("content.bots.") }

    private fun written(w: GeneralBotCreator.BotScriptPulse) = JSONObject().also { o ->
        val s = w.botScript; val p = s.bot
        o["name"] = p.username; o["script"] = s.javaClass.simpleName
        (s as? Adventurer)?.let { o["style"] = it.style.name }
        (s as? GreenDragonKiller)?.let { o["style"] = it.style.name }
        o["levels"] = (0 until Skills.NUM_SKILLS).map { p.skills.getStaticLevel(it) }
        o["bank"] = items(p.bank)
        body(p, o)
        o["does"] = Passage.fields(s)
        o["is"] = JSONObject().also { e -> states(s).forEach { f -> (f.get(s) as Enum<*>?)?.let { e[f.name] = it.name } } }
        o["rests"] = w.randomDelay
    }

    private fun states(s: Script) = s.javaClass.declaredFields.filter { it.type.isEnum && !Modifier.isStatic(it.modifiers) && !Modifier.isFinal(it.modifiers) }.onEach { it.isAccessible = true }

    private fun script(o: JSONObject): Script? {
        val style = (o["style"] as? String)?.let { n -> CombatStyle.values().firstOrNull { it.name == n } } ?: CombatStyle.MELEE
        return when (val kind = o["script"]) {
            "Adventurer" -> Adventurer(style)
            "GreenDragonKiller" -> GreenDragonKiller(style)
            else -> try { Class.forName("content.bots.$kind").getDeclaredConstructor().newInstance() as Script } catch (e: ReflectiveOperationException) { null }
        }
    }

    /** The walkers [come]: one here already takes [come]'s last step, one that is not is made, and whoever else walked here has gone. */
    private fun walk(come: List<JSONObject>, adventurers: Int): List<Pair<Player, JSONObject>> {
        ImmerseWorld.expect(adventurers)
        val names = come.mapTo(HashSet()) { it["name"] }
        val here = HashMap<String, GeneralBotCreator.BotScriptPulse>()
        for (w in walkers()) if (w.botScript.bot.username in names) here[w.botScript.bot.username] = w else gone(w)
        return come.mapNotNull { o -> try { going(o, here[o["name"]])?.let { it to o } } catch (e: Exception) { log(Along::class.java, Log.ERR, "${o["name"]} did not come along: ${e.stackTraceToString()}"); null } }
    }

    private fun gone(w: GeneralBotCreator.BotScriptPulse) {
        w.botScript.running = false; w.randomDelay = 0
        AIRepository.PulseRepository.remove(w.botScript.bot.username.lowercase())
        AIPlayer.deregister((w.botScript.bot as AIPlayer).uid)
    }

    @Suppress("UNCHECKED_CAST")
    private fun going(o: JSONObject, here: GeneralBotCreator.BotScriptPulse?): Player? {
        val w = here ?: run {
            val s = script(o) ?: return null
            val (x, y, z) = ints(o["at"])
            GeneralBotCreator(s, AIPlayer(Location.create(x, y, z), o["name"] as String))
            AIRepository.PulseRepository.getValue(s.bot.username.lowercase())
        }
        val s = w.botScript; val p = s.bot
        ints(o["levels"]).forEachIndexed { skill, n -> if (p.skills.getStaticLevel(skill) != n) { p.skills.setStaticLevel(skill, n); p.skills.setLevel(skill, n) } }
        p.skills.updateCombatLevel()
        put(p.bank, o["bank"])
        wear(p, o)
        Passage.fill(s, o["does"] as Map<*, *>)
        val states = o["is"] as Map<String, String>
        for (f in states(s)) f.type.enumConstants.firstOrNull { (it as Enum<*>).name == states[f.name] }?.let { f.set(s, it) }
        // what a script makes as it starts, and this one is past that
        s.javaClass.declaredFields.firstOrNull { it.type == ScriptAPI.BottingOverlay::class.java }?.let { it.isAccessible = true; if (it.get(s) == null) it.set(s, s.scriptAPI.getOverlay()) }
        w.randomDelay = int(o["rests"])
        return p
    }
}

package tests

import TestUtils
import core.ServerConstants
import core.cache.def.impl.SceneryDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.interaction.PluginInteractionManager
import core.game.interaction.UseWithHandler
import core.game.system.config.DoorConfigLoader
import core.plugin.ClassScanner
import content.skill.construction.BuildHotspot
import content.skill.construction.Decoration
import content.stubs.GenericContainers
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * A scenery listener answers only a click on the id it is registered on (or on the map's parent of what the player is
 * shown: PacketProcessor tries both). This scans every scenery id content listens on against the ids that can be
 * clicked: placed by the map, added by object_overrides.json, or named in a spawn or replace call in the source
 * (SceneryBuilder, addScenery, replaceScenery, transform, a Scenery constructed from an id), then, to a fixed point, the
 * multiloc children of those (the varbit or varp form shown), a door's open or closed twin (door_configs), and the open or
 * shut model of a container (GenericContainers) or of drawers, a wardrobe or a cupboard (DoorManagingPlugin). Two more
 * groups are counted apart: POH furniture and hotspots (BuildHotspot, Decoration), and the states of a reachable object
 * (the same name and the same handler, swapped in through a variable). The rest is written to
 * target/listener-ids-on-map.txt with its owner, the line that names it, and the map's same-named ids nearby; squares the
 * decoder could not read (no XTEA key) are listed, as ids there are unknown. Quest content may not add to the list.
 */
class ListenerIdsOnMapTest {
    private val sceneryType = IntType.SCENERY.ordinal

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(owner: Any, cls: Class<*>, name: String): T = cls.getDeclaredField(name).apply { isAccessible = true }.get(owner) as T
    private fun owner(handler: Any?): String = handler?.javaClass?.name?.substringBefore('$') ?: "?"

    /** Scenery id -> "option by owner" for every listener, use-with and legacy plugin on scenery. */
    private fun listened(): Map<Int, MutableSet<String>> {
        val out = HashMap<Int, MutableSet<String>>()
        fun put(id: Int, what: String) { out.getOrPut(id) { sortedSetOf() }.add(what) }
        val il = InteractionListeners
        for ((k, v) in field<Map<String, Any?>>(il, il.javaClass, "listeners")) {
            val p = k.split(':')
            if (p.size == 3 && p[1].toInt() == sceneryType) put(p[0].toInt(), "${p[2]} by ${owner(v)}")
        }
        for ((k, v) in field<Map<String, Any?>>(il, il.javaClass, "useWithListeners")) {
            val p = k.split(':')
            if (p[2].toInt() == sceneryType) put(p[1].toInt(), "use ${p[0]} by ${owner(v)}")
        }
        for ((k, v) in field<Map<String, Any?>>(il, il.javaClass, "useAnyWithListeners")) {
            val p = k.split(':')
            if (p[1].toInt() == sceneryType) put(p[0].toInt(), "use any by ${owner(v)}")
        }
        for ((id, d) in SceneryDefinition.getDefinitions()) for ((k, v) in d.handlers) if (k.startsWith("option:")) put(id, "${k.removePrefix("option:")} by ${owner(v)} (plugin)")
        for ((key, handlers) in field<Map<Int, List<UseWithHandler>>>(UseWithHandler::class.java, UseWithHandler::class.java, "HANDLERS"))
            if (key shr 16 == UseWithHandler.OBJECT_TYPE) for (h in handlers) put(key and 0xFFFF, "use by ${owner(h)} (plugin)")
        for ((id, v) in field<Map<Int, Any?>>(PluginInteractionManager::class.java, PluginInteractionManager::class.java, "objectInteractions")) put(id, "interaction by ${owner(v)} (plugin)")
        return out
    }

    private val constant = Regex("""\b(?:Scenery|SceneryObj|Objects|ObjectID|SceneryIds)\.[A-Z0-9_]*?_(\d+)\b""")
    private val literal = Regex("""\b(?:Scenery|transform|addScenery|Constructed)\(\s*(\d+)\b""")
    private val replaceArgs = Regex("""\breplaceScenery\(([^;]*)""")
    private val number = Regex("""(?<![\w.])(\d{2,5})(?![\w.])""")
    private val spawning = Regex("""SceneryBuilder|addScenery|replaceScenery|\.transform\(|\bScenery\(|Constructed\(""")
    private val named = Regex("""\b(?:val|int|int\[])\s+([A-Z][A-Z0-9_]*)\s*(?::\s*\w+)?\s*=\s*(?:intArrayOf\(|new int\[]\s*\{)?([\w.,\s]+)""")
    private val upper = Regex("""\b(?:([A-Z]\w*)\.)?([A-Z][A-Z0-9_]+)\b""")

    /** Ids named on a line of src/main that spawns or replaces scenery: a scenery constant, the id literal a call starts
     * with, any number among replaceScenery's arguments, or an UPPER_CASE constant (a number or an int array) set in the
     * same file, or in the file its qualifier names (`DttdListeners.DOORS`). Loose on purpose (any such id on the line
     * counts), so an id here may still be unreachable; an id reached only through a variable is missed and shows below. */
    private fun spawnedInSource(): Set<Int> {
        val out = HashSet<Int>()
        val files = File("src/main").walkTopDown().filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }.toList()
        val consts = HashMap<String, HashMap<String, List<Int>>>() // file stem -> constant -> ids
        for (f in files) for (line in f.readLines()) named.findAll(line).forEach { m ->
            val v = m.groupValues[2]
            consts.getOrPut(f.nameWithoutExtension) { HashMap() }[m.groupValues[1]] = (number.findAll(v) + constant.findAll(v)).map { it.groupValues[1].toInt() }.toList()
        }
        for (f in files) for (line in f.readLines()) {
            if (!spawning.containsMatchIn(line)) continue
            constant.findAll(line).forEach { out.add(it.groupValues[1].toInt()) }
            literal.findAll(line).forEach { out.add(it.groupValues[1].toInt()) }
            replaceArgs.findAll(line).forEach { m -> number.findAll(m.groupValues[1]).forEach { out.add(it.groupValues[1].toInt()) } }
            upper.findAll(line).forEach { m -> consts[m.groupValues[1].ifEmpty { f.nameWithoutExtension }]?.get(m.groupValues[2])?.let { out.addAll(it) } }
        }
        return out
    }

    private fun overrides(): Set<Int> = (JSONParser().parse(File(ServerConstants.CONFIG_PATH + "object_overrides.json").readText()) as JSONArray)
        .map { it as JSONObject }.filter { it["mode"] == "add" }.map { it["id"].toString().toInt() }.toSet()

    /** The line of the owner's source that names [id] (its constant's suffix or the bare number). */
    private fun where(id: Int, owners: Set<String>): String {
        val pattern = Regex("""(_$id\b|(?<![\w.])$id(?![\w.]))""")
        for (cls in owners) {
            val base = "src/main/" + cls.replace('.', '/')
            val files = listOf(File("$base.kt"), File("$base.java")).filter { it.isFile }.ifEmpty { File(base).parentFile?.listFiles()?.filter { it.isFile }?.toList() ?: emptyList() }
            for (f in files) f.readLines().forEachIndexed { i, l -> if (pattern.containsMatchIn(l)) return "${f.path.removePrefix("src/main/")}:${i + 1}" }
        }
        return "?"
    }

    @Test
    fun everySceneryListenerIdCanBeClicked() {
        TestUtils.preTestSetup()
        ClassScanner.scanClasspath()
        ClassScanner.loadPureInterfaces()
        ClassScanner.loadSideEffectfulPlugins()
        val defs = SceneryDefinition.getDefinitions()
        val listened = listened()

        val squares = MapSquares.all()
        val placed = HashSet<Int>()
        val unreadPlaced = HashSet<Int>()
        for (s in squares) for (i in s.objects.indices step 4) (if (s.clean) placed else unreadPlaced).add(s.objects[i])
        val unread = squares.count { !it.clean }

        val overrides = overrides()
        val spawned = spawnedInSource()
        fun children(id: Int) = defs[id]?.childrenIds?.filter { it >= 0 } ?: emptyList()
        // what can be on the map: placed or added, then their shown forms and door twins, to a fixed point
        val reach = HashSet<Int>().apply { addAll(placed); addAll(overrides); addAll(spawned) }
        var frontier: Collection<Int> = reach.toList()
        while (frontier.isNotEmpty()) {
            val next = ArrayList<Int>()
            for (id in frontier) {
                for (c in children(id)) if (reach.add(c)) next.add(c)
                DoorConfigLoader.forId(id)?.replaceId?.let { if (reach.add(it)) next.add(it) }
                // a chest, cupboard or wardrobe's open or shut model (GenericContainers.swap's pair rule)
                for (o in listOf("open", "shut")) GenericContainers.swap(id, o).let { if (it >= 0 && reach.add(it)) next.add(it) }
                // drawers, wardrobes and cupboards open to the next id and shut to the one before (DoorManagingPlugin)
                val n = defs[id]?.name?.lowercase() ?: ""
                if ("drawers" in n || "wardrobe" in n || "cupboard" in n) {
                    if (defs[id]!!.hasAction("open") && reach.add(id + 1)) next.add(id + 1)
                    if ((defs[id]!!.hasAction("shut") || defs[id]!!.hasAction("close")) && reach.add(id - 1)) next.add(id - 1)
                }
            }
            frontier = next
        }
        val anyChild = defs.values.flatMap { d -> d.childrenIds?.filter { it >= 0 } ?: emptyList() }.toSet()

        // POH furniture and hotspots: built by BuildingUtils from these tables, into the house's own instance
        val poh = HashSet<Int>()
        for (e in BuildHotspot.values()) poh.addAll(field<IntArray?>(e, BuildHotspot::class.java, "objectIds")?.toList() ?: emptyList())
        for (e in Decoration.values()) {
            poh.add(field<Int>(e, Decoration::class.java, "objectId"))
            poh.addAll(field<IntArray?>(e, Decoration::class.java, "objectIds")?.toList() ?: emptyList())
        }
        fun name(id: Int) = defs[id]?.name
        // a state of an object that is there: the same name and the same handler as a reachable id (crane, cog or
        // cupboard states swapped in by a replace whose id is a variable)
        fun stateOf(id: Int) = reach.any { r -> name(r) == name(id) && listened[r]?.any { it in listened.getValue(id) } == true }

        val unreachable = listened.keys.filter { it !in reach }
        val inPoh = unreachable.filter { it in poh }
        val states = unreachable.filter { it !in poh && stateOf(it) }
        val missing = unreachable.filter { it !in poh && it !in states }.sorted()
        val report = StringBuilder()
        report.append("scenery ids listened on: ${listened.size}; placed by the map: ${listened.keys.count { it in placed }}; ")
        report.append("reachable otherwise: ${listened.keys.count { it in reach && it !in placed }}; POH furniture: ${inPoh.size}; ")
        report.append("states of a reachable object: ${states.size}; unreachable: ${missing.size}\n")
        report.append("squares the decoder could not read ($unread, their ids unknown): ${squares.filter { !it.clean }.joinToString(" ") { "${(it.rx shl 8) or it.ry}" }}\n")
        for (id in missing) {
            val d = defs[id]
            val tag = when {
                d == null || d.name == null -> "not in cache"
                id in unreadPlaced -> "only in an unread square"
                id in anyChild -> "child of an unplaced multiloc"
                else -> "nowhere"
            }
            val owners = listened.getValue(id).map { it.substringAfter(" by ").substringBefore(" (") }.toSet()
            // the map's own ids of this name with the listened option and nothing listening on it: the likely id meant
            val options = listened.getValue(id).map { it.substringBefore(" by ") }.filter { !it.startsWith("use") }.toSet()
            val meant = if (d?.name == null || d.name == "null") emptyList() else placed.filter { p ->
                defs[p]?.name == d.name && options.any { o -> defs[p]!!.options?.any { it?.lowercase() == o } == true && listened[p]?.none { it.startsWith("$o by") } != false }
            }.sortedBy { Math.abs(it - id) }.take(3)
            var hint = if (meant.isEmpty()) "" else " map has unhandled ${meant.joinToString(",")}"
            // its neighbours of the same name, as the map has them: + placed, ~ reachable, - neither
            val near = (id - 3..id + 3).filter { it != id && defs[it]?.name == d?.name && d?.name != null }
            if (near.isNotEmpty()) hint += " near " + near.joinToString(",") { "$it${if (it in placed) "+" else if (it in reach) "~" else "-"}" }
            report.append("MISSING $id '${d?.name}' [$tag]$hint ${where(id, owners)} :: ${listened.getValue(id).joinToString("; ")}\n")
        }
        println(report)
        File("target/listener-ids-on-map.txt").writeText(report.toString())

        val quest = missing.filter { id -> listened.getValue(id).any { " by content.quest." in it } && id !in QUEST_LOOKED_AT }
        assertEquals(emptyList<String>(), quest.map { "$it '${defs[it]?.name}' ${listened.getValue(it).first()}" },
            "quest listeners on ids no click can reach (the full list is in target/listener-ids-on-map.txt)")
    }

    /** Every object the map and the overrides place: id to tiles ([x, y, z]), and the squares that could not be read. */
    private fun placements(): Pair<Map<Int, List<IntArray>>, Set<Int>> {
        val out = HashMap<Int, MutableList<IntArray>>(); val unread = HashSet<Int>()
        for (s in MapSquares.all()) {
            if (!s.clean) unread.add((s.rx shl 8) or s.ry)
            for (i in s.objects.indices step 4) out.getOrPut(s.objects[i]) { ArrayList() }.add(intArrayOf(s.objects[i + 1], s.objects[i + 2], s.objects[i + 3]))
        }
        for (o in JSONParser().parse(File(ServerConstants.CONFIG_PATH + "object_overrides.json").readText()) as JSONArray) { o as JSONObject
            if (o["mode"] == "add") out.getOrPut(o["id"].toString().toInt()) { ArrayList() }.add(o["location"].toString().split(",").map { it.trim().toInt() }.toIntArray())
        }
        return out to unread
    }

    private fun guides(): List<JSONObject> = File("../wiki/pages").walkTopDown().filter { it.name == "Quick guide.wikitext" }
        .mapNotNull { Regex("<questhelper>(.*)</questhelper>", RegexOption.DOT_MATCHES_ALL).find(it.readText())?.groupValues?.get(1) }
        .map { JSONParser().parse(it) as JSONObject }.toList()

    /** A guide's click on an object names one that stands there (a changing object in any of its forms, a door either way);
     * one the quest puts there itself says `spawned`. */
    @Test
    fun everyObjectAGuideClicksStandsWhereItSays() {
        TestUtils.preTestSetup()
        val defs = SceneryDefinition.getDefinitions(); val (placed, unread) = placements()
        val names = HashMap<Triple<Int, Int, Int>, MutableSet<String>>()
        for ((id, spots) in placed) {
            val forms = listOf(id) + (defs[id]?.childrenIds?.toList() ?: emptyList()) + listOfNotNull(DoorConfigLoader.forId(id)?.replaceId)
            val called = forms.mapNotNull { defs[it]?.name?.lowercase() }
            for ((x, y, z) in spots) names.getOrPut(Triple(x, y, z)) { HashSet() }.addAll(called)
        }
        // people, things on the ground and places ("under the tower") are not this test's
        val objects = defs.values.mapNotNullTo(HashSet()) { it.name?.lowercase() }
        for (file in listOf("npc_configs.json", "item_configs.json")) for (o in JSONParser().parse(File(ServerConstants.CONFIG_PATH + file).readText()) as JSONArray) objects.remove((o as JSONObject)["name"]?.toString()?.lowercase())
        val wrong = sortedSetOf<String>()
        for (g in guides()) for (s in (g["steps"] as? JSONArray).orEmpty()) { s as JSONObject
            for (leg in (s["route"] as? JSONArray).orEmpty().map { it as JSONObject } + s) {
                val t = leg["target"] as? JSONObject ?: continue; val a = leg["action"] as? JSONObject ?: continue
                if ((a["option"] ?: a["use"]) == null || a["item"] != null || t["npc"] != null || t["obj"] != null || t["spawned"] == true || t["x"] == null) continue
                val (x, y, z) = listOf("x", "y", "z").map { (t[it] as? Number)?.toInt() ?: 0 }
                val name = t["name"].toString().lowercase()
                if (name !in objects && t["loc"] == null || ((x shr 6) shl 8) or (y shr 6) in unread) continue
                if ((x - 3..x + 3).none { i -> (y - 3..y + 3).any { j -> names[Triple(i, j, z)]?.contains(name) == true } }) wrong.add("${g["name"]} ${s["id"]}: $name at $x,$y,$z")
            }
        }
        File("target/guide-objects.txt").writeText(wrong.joinToString("\n"))
        assertEquals(emptyList<String>(), wrong.toList())
    }

    /** What a quest listens on stands near the places its code and its guide name, not only somewhere else on the map; and
     * an object that changes with a variable has that variable named in the source, or nobody ever sees the form. */
    @Test
    fun aQuestsObjectsStandWhereTheQuestIs() {
        TestUtils.preTestSetup(); ClassScanner.scanClasspath(); ClassScanner.loadPureInterfaces(); ClassScanner.loadSideEffectfulPlugins()
        val defs = SceneryDefinition.getDefinitions(); val (placed, _) = placements(); val spawned = spawnedInSource()
        val shownBy = HashMap<Int, MutableList<Int>>()
        for (id in placed.keys) defs[id]?.childrenIds?.forEachIndexed { i, c -> if (c >= 0 && i < defs[id]!!.childrenIds.size - 1) shownBy.getOrPut(c) { ArrayList() }.add(id) }
        val source = File("src/main").walkTopDown().filter { it.extension == "kt" || it.extension == "java" }.associate { it.invariantSeparatorsPath to it.readText() }
        val numbers = source.values.flatMapTo(HashSet()) { t -> Regex("""(?<![\w.])\d{2,5}(?![\w.])|(?<=_)\d{2,5}\b""").findAll(t).map { it.value.toInt() } }
        val guideTiles = guides().associate { g -> g["name"].toString().lowercase().replace(Regex("[^a-z0-9]"), "") to Regex(""""x":(\d+)[^{}]*?"y":(\d+)|"y":(\d+)[^{}]*?"x":(\d+)""").findAll(g.toString())
            .map { m -> if (m.groupValues[1] != "") m.groupValues[1].toInt() to m.groupValues[2].toInt() else m.groupValues[4].toInt() to m.groupValues[3].toInt() }.toList() }
        fun ground(pkg: String): List<Pair<Int, Int>> = source.filterKeys { "/content/quest/$pkg/" in it }.values.flatMap { t ->
            Regex("""\b(\d{3,5}), *(\d{3,5})\b""").findAll(t).map { it.groupValues[1].toInt() to it.groupValues[2].toInt() } +
                Regex("""(?:[rR]egion\w*\(|regionId *== *)(\d{4,5})\b""").findAll(t).map { (it.groupValues[1].toInt() shr 8) * 64 + 32 to (it.groupValues[1].toInt() and 255) * 64 + 32 }
        } + guideTiles.filterKeys { it.replace(Regex("^the|quest$"), "").let { k -> k == pkg.removePrefix("the") || k.startsWith(pkg) } }.values.flatten()
        val grounds = HashMap<String, List<Pair<Int, Int>>>(); val wrong = sortedSetOf<String>()
        for ((id, who) in listened()) for (w in who) {
            val pkg = Regex("""by content\.quest\.(\w+)\.""").find(w)?.groupValues?.get(1) ?: continue
            if (w.startsWith("use") || w.startsWith("interaction") || id in QUEST_ELSEWHERE) continue
            val wrappers = shownBy[id].orEmpty(); val spots = placed[id].orEmpty() + wrappers.flatMap { placed[it]!! }
            if (id in spawned || spots.isEmpty()) continue
            val here = grounds.getOrPut(pkg) { ground(pkg) }
            if (here.isNotEmpty() && spots.none { s -> here.any { Math.abs(it.first - s[0]) <= 64 && Math.abs(it.second - s[1]) <= 64 } }) wrong.add("$pkg: $id '${defs[id]?.name}' stands only at ${spots.first().toList()}")
            val variables = wrappers.flatMap { listOf("configFileId", "configId").map { f -> field<Int>(defs[it]!!, SceneryDefinition::class.java, f) } }.filter { it > 0 }
            if (id !in placed && variables.isNotEmpty() && variables.none { it in numbers } && wrappers.none { defs[it]!!.childrenIds[0] == id }) wrong.add("$pkg: $id '${defs[id]?.name}' is a form of ${wrappers.first()} that nothing in the source shows (variable $variables)")
        }
        File("target/quest-objects.txt").writeText(wrong.joinToString("\n"))
        assertEquals(emptyList<String>(), wrong.toList())
    }

    /** Whoever a quest listens to is in the world: spawned, or made by some line of the source. A click reaches an NPC by its
     * own id or by the form it shows (PacketProcessor tries both), but a quest that asks `when (npc.id)` is told the
     * NPC's own id alone, so an id in such a branch that is only a form is never met: nobody could recruit the Warriors'
     * Guild's master, who stands there as 8267 and shows as 4286. */
    @Test
    fun whoeverAQuestListensToIsInTheWorld() {
        TestUtils.preTestSetup(); ClassScanner.scanClasspath(); ClassScanner.loadPureInterfaces(); ClassScanner.loadSideEffectfulPlugins()
        val defs = core.cache.def.impl.NPCDefinition.getDefinitions()
        val source = File("src/main").walkTopDown().filter { it.extension == "kt" || it.extension == "java" }.associate { it.invariantSeparatorsPath to it.readText() }
        val quests = source.filterKeys { "/content/quest/" in it }
        fun pkg(path: String) = path.substringAfter("/content/quest/").substringBefore('/')
        // each quest's own constants, by name
        val ids = Regex("""(?<![\w.])\d{1,5}(?![\w.])|(?<=_)\d{1,5}\b""")
        val consts = HashMap<String, HashMap<String, List<Int>>>()
        for ((path, t) in quests) Regex("""\bval ([A-Z][A-Z0-9_]*)(?:: \w+)? = (intArrayOf\([^)]*\)|[\w.]+)""").findAll(t).forEach { m ->
            consts.getOrPut(pkg(path)) { HashMap() }[m.groupValues[1]] = ids.findAll(m.groupValues[2]).map { it.value.toInt() }.toList() }
        val real = (JSONParser().parse(File(ServerConstants.CONFIG_PATH + "npc_spawns.json").readText()) as JSONArray).mapTo(HashSet()) { (it as JSONObject)["npc_id"].toString().toInt() }
        // a line that makes or changes an NPC, with every NPC id it names (an item's number is no NPC's; [loose] takes any)
        val loose = HashSet<Int>()
        val making = Regex("""\bNPC\(|NPC\.create\(|[sS]pawn|ransform\(|\bmake\w*\(|\badd\w*\(|\bcreate\w*\(|\bput\w*\(|\bplace\w*\(|\bnpc\(""")
        val bare = Regex("""(?<![\w.])\d{1,5}(?![\w.])"""); val named = Regex("""\bNPCs\.\w+?_(\d+)\b"""); val surely = Regex("""\bNPC\(|NPC\.create\(|[sS]pawn\w*\(|ransform\w*\(""")
        for ((path, t) in source) for (line in t.lineSequence()) if (making.containsMatchIn(line)) {
            ids.findAll(line).forEach { loose += it.value.toInt() }
            named.findAll(line).forEach { real += it.groupValues[1].toInt() }
            if (surely.containsMatchIn(line) && "Item(" !in line) bare.findAll(line).forEach { real += it.value.toInt() }
            consts[pkg(path)]?.let { c -> Regex("""\b[A-Z][A-Z0-9_]+\b""").findAll(line).forEach { m -> c[m.value]?.let { real += it } } }
        }
        loose += real
        val forms = loose.flatMapTo(HashSet()) { defs[it]?.childNPCIds?.filter { c -> c >= 0 } ?: emptyList() }
        val heard = HashMap<Int, MutableSet<String>>()
        for ((k, v) in field<Map<String, Any?>>(InteractionListeners, InteractionListeners.javaClass, "listeners")) {
            val p = k.split(':')
            if (p.size == 3 && p[1].toInt() == IntType.NPC.ordinal) heard.getOrPut(p[0].toInt()) { sortedSetOf() }.add("${p[2]} by ${owner(v)}")
        }
        // one of several ids with one name and one handler, another of which is there
        fun another(id: Int) = heard.any { (o, who) -> o != id && (o in loose || o in forms) && defs[o]?.name == defs[id]?.name && who.any { it in heard.getValue(id) } }
        val wrong = sortedSetOf<String>()
        for ((id, who) in heard) if (id !in loose && id !in forms && !another(id)) who.firstOrNull { " by content.quest." in it }?.let { wrong.add("$id '${defs[id]?.name}' $it") }
        for ((path, t) in quests) if ("getShownNPC" !in t) for (m in Regex("""(?m)^\s*((?:\w+\.)?[A-Z][A-Z0-9_]+(?:, *(?:\w+\.)?[A-Z][A-Z0-9_]+)*) ->""").findAll(t)) for (name in m.groupValues[1].split(',').map { it.trim().substringAfter('.') }) {
            val id = consts[pkg(path)]?.get(name)?.singleOrNull() ?: continue
            if (id !in real && defs[id]?.name?.lowercase()?.contains(name.substringBefore('_').lowercase()) == true) wrong.add("$id '${defs[id]?.name}' $name in a when of ${path.substringAfter("/content/quest/")}" + if (id in forms) ", a form of ${real.filter { r -> defs[r]?.childNPCIds?.contains(id) == true }}" else "")
        }
        File("target/quest-npcs.txt").writeText(wrong.joinToString("\n"))
        assertEquals(emptyList<String>(), wrong.filter { it.substringBefore(' ').toInt() !in NPCS_LOOKED_AT })
    }

    /** Quest NPC ids the scan cannot follow, each read by hand. */
    private val NPCS_LOOKED_AT = setOf(
        1254,                   // Shades of Mort'ton: Razmire cured, the form curedForm() gives him
        1882, 6158, 6160, 6161, 6162, // King's Ransom: the knights of the Keep's cell and the battle, made from their maps of ids
        5893,                   // Dream Mentor: the fallen man, the form DreamCave chooses by the stage
        6299, 6300,             // The Path of Glouphrie: the monoliths of the player's own room, made from MONOLITHS
        8003, 8004, 8005, 8006, 8017, 8018, // Meeting History: the people of the two pasts, made from its tables of places
        2661, 3033,             // Defender of Varrock's second Reldo, beside the first; Garai of Nardah, whom this world does not have
        4334,                   // Death to the Dorgeshuun: Sigmund's prayer against magic, pray() transforms him
        8452, 8453,             // While Guthix Sleeps: Movario and Darve at the stone, heard in its scene; neither stands there to be asked
    ) + (8917..8921) // Missing My Mummy: the queen by how well she is restored, PHARAOH_QUEEN plus what is missing

    /** Quest objects that do stand away from the places the quest's code and guide name, each read by hand. */
    private val QUEST_ELSEWHERE = setOf(
        99,                     // Temple of Ikov: the shiny key's door in McGrubor's Wood
        1755,                   // Dragon Slayer: the Karamja volcano's ladder; the handler climbs any other as a ladder
        10194,                  // Horror from the Deep: the ladder from the dagannoth kings' cave up to the lighthouse
        17382,                  // Elemental Workshop II: the Exam Centre's bookcase, where the quest starts
        23057, 23058,           // What Lies Below: the statue over the Tunnel of Chaos, east of Varrock
    )

    /** Quest ids the scan cannot follow, each read by hand: reached through a variable, in an instance, or harmless. */
    private val QUEST_LOOKED_AT = setOf(
        18636,                  // Elemental Workshop II: a crane state, swapped in from craneStates by index
        2349,                   // Family Crest: the perfect gold bar's furnace list carries a brick; the furnaces are there
        1550,                   // Fishing Contest: the garlic's item id in the pipe interaction's mixed id list
        15061,                  // The Restless Ghost: an unnamed id in the coffin list; the coffin itself is placed
        3343,                   // Underground Pass: one of the climb-over rock ids, the others are placed
        29741,                  // Kennith's Concerns: the vents added in the mine instance from a when (29741 or 29742)
        41160,                  // While Guthix Sleeps: the mysterious stone, set on its plinth at startup by WgsWorld.place(id, at)
        40947,                  // While Guthix Sleeps: the way behind the painting, opened from the painting itself
        38829, 38830, 38831, 38832, 38833, // Summer's End: graves swapped in by BeastRealm.replace from GRAVES_BLESS
    ) + (30470..30485) + // Legacy of Seergaze: pyre states, replaceScenery(pyre, logs.loaded + 8)
        setOf(39364, 39365, 39368, 39369, 39371, 39373, 39374, 39376, 39377, 39379, 39380, 39382, 39383, 39385, 39387, 39388) + // Swept Away: addScenery(id) from PATTERN
        setOf(59600) + // The Curse of Arrav: the cave entrance, added on Trollweiss at startup by ArravListeners.place(id, at)
        setOf(60010) + // The Tale of the Muspah: the ice block's bore form, added in the cave's instance from a when on the stage
        setOf(60094, 60095, 60096, 60105, 60106, 60107, 60111, 60113) + // Missing My Mummy: sarcophagus, shelf and statue states, MummyTomb.swap in the tomb's instance
        setOf(60115, 60117, 60118, 60119, 60120) + // Missing My Mummy: the restored statues, swapped in from BROKEN_STATUES' values
        (61181..61190) // The Temple at Senntisten: Ghorrock's radiant pedestals and the pipe with its globe, replaceScenery(there, want)
}

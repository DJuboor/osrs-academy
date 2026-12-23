package platform.live

import core.api.EquipmentSlot
import core.api.equipSlot
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.link.IronmanMode
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.repository.Repository
import org.json.simple.JSONValue
import java.io.File
import java.time.LocalDate

/**
 * The whole academy at once, for the hiscores and the map's legend: every character with a save (offline, read from
 * data/players) or online (read live), with skills, gear, bank and quest points; daily snapshots of everyone's XP
 * (data/logs/live/snapshots) for "today" and the history; the names that have ever been agents.
 */
object Academy {
    /** One character's state, from the engine or its save. */
    class Char(
        val name: String, val online: Boolean, val levels: IntArray, val xp: DoubleArray,
        val worn: List<Int>, val owned: List<Pair<Int, Int>>, val bank: List<Pair<Int, Int>>, val capacity: Int,
        val questPoints: Int, val x: Int, val y: Int, val z: Int,
        /** who plays it ([Actor]) */
        val actor: String = Actor.PERSON,
        /** what is worn with its amounts (a stack of arrows), for the wealth ranking */
        val wornCounts: List<Pair<Int, Int>> = worn.map { it to 1 },
        /** its player keeps the bank off the public hiscores ([Profiles.BANK_PRIVATE]) */
        val bankPrivate: Boolean = false,
        /** seconds played ([platform.scaling.Telemetry.played]) */
        val played: Long = 0,
        /** seconds spent in each skill, by skill id ([platform.scaling.Telemetry.skillMs]) */
        val skillSeconds: LongArray = LongArray(0),
        /** it plays in an ironman mode (standard, hardcore, ultimate or group) */
        val ironman: Boolean = false,
        /** a staff command set its levels or XP ([Profiles.STAFF_SET]) */
        val staffSet: Boolean = false,
        /** it plays as a Group Iron Man */
        val group: Boolean = false,
    ) {
        /** what is carried: [owned] is that, then the bank */
        val carried: List<Pair<Int, Int>> get() = owned.subList(0, owned.size - bank.size)
    }

    private val dir = File("data/logs/live")
    private val agentsFile = File(dir, "agents.txt")
    private val agents: MutableSet<String> = java.util.Collections.synchronizedSet(LinkedHashSet<String>().also { s ->
        try { if (agentsFile.isFile) s.addAll(agentsFile.readLines().filter { it.isNotBlank() }) } catch (_: Exception) {}
    })

    /** Called with the roster: an agent's name is remembered, so it stays a resident while offline. */
    fun sawAgent(name: String) {
        if (name !in people && agents.add(name)) try { dir.mkdirs(); agentsFile.appendText("$name\n") } catch (_: Exception) {}
    }

    /** The names a person has played at a game client: never a resident, though the agent layer logs them in too (a
     *  test, a quest run, the owner's own AI). */
    private val peopleFile = File(dir, "people.txt")
    private val people: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet<String>().also { s ->
        try { if (peopleFile.isFile) s.addAll(peopleFile.readLines().filter { it.isNotBlank() }) } catch (_: Exception) {}
    })

    /** [name] is at a game client now. */
    fun sawPerson(name: String) {
        if (people.add(name)) try { dir.mkdirs(); peopleFile.appendText("$name\n") } catch (_: Exception) {}
    }

    fun isPerson(name: String) = name in people

    /** The names a player's own AI has played (PlayerMcp's `login`): the staff portal tells them from people ([Visitors]). */
    private val playersAiFile = File(dir, "player-ais.txt")
    private val playersAi: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet<String>().also { s ->
        try { if (playersAiFile.isFile) s.addAll(playersAiFile.readLines().filter { it.isNotBlank() }) } catch (_: Exception) {}
    })

    fun sawPlayersAi(name: String) {
        if (playersAi.add(name)) try { dir.mkdirs(); playersAiFile.appendText("$name\n") } catch (_: Exception) {}
    }

    fun isPlayersAi(name: String) = name in playersAi

    fun kind(name: String) = if (name in agents && name !in people) "resident" else "person"

    /** An alt is named "<owner> <role><n>" ("thorn_pker1" in the engine; the agents daemon's convention, e.g. "thorn pker1"); anyone else has no owner. */
    fun owner(name: String): String? = Regex("""^([a-z0-9]+)[ _][a-z]+\d+$""").find(name)?.groupValues?.get(1)

    private fun skillName(i: Int) = Skills.SKILL_NAME[i].let { if (it == "Runecrafting") "Runecraft" else it }
    val SKILLS: List<String> get() = Skills.SKILL_NAME.indices.map { skillName(it) }

    fun live(p: Player): Char {
        val n = Skills.SKILL_NAME.size
        val actor = Actor.of(p)
        if (actor == Actor.PERSON || actor == Actor.COPILOT) sawPerson(Live.key(p))
        val played = platform.scaling.Telemetry.played(p).toLong()
        val skillSeconds = LongArray(n) { platform.scaling.Telemetry.skillMs(p, it) / 1000 }
        val bank = p.bank.toArray().filterNotNull().map { it.id to it.amount }
        val inv = p.inventory.toArray().filterNotNull().map { it.id to it.amount }
        // a person fighting in a duel task's kit is their own self here, not the kit (platform.rl.Seat)
        platform.rl.Seat.own(p)?.let { o -> return Char(Live.key(p), true, o.levels, o.xp, o.worn, o.carried + bank, bank, p.bank.capacity(), p.questRepository.points,
            p.location.x, p.location.y, p.location.z, actor, o.worn.map { it to 1 }, Profiles.bankPrivate(p), played, skillSeconds, ironman(p), Profiles.staffSet(p), group(p)) }
        return Char(Live.key(p), true, IntArray(n) { p.skills.getStaticLevel(it) }, DoubleArray(n) { p.skills.getExperience(it) },
            p.equipment.toArray().filterNotNull().map { it.id }, inv + bank, bank, p.bank.capacity(), p.questRepository.points,
            p.location.x, p.location.y, p.location.z, actor, p.equipment.toArray().filterNotNull().map { it.id to it.amount }, Profiles.bankPrivate(p), played, skillSeconds, ironman(p), Profiles.staffSet(p), group(p))
    }

    private fun ironman(p: Player) = p.ironmanManager.mode != core.game.node.entity.player.link.IronmanMode.NONE
    private fun group(p: Player) = p.ironmanManager.mode == IronmanMode.GROUP

    private fun num(v: Any?) = v?.toString()?.toDoubleOrNull() ?: 0.0
    private fun items(v: Any?): List<Pair<Int, Int>> = (v as? List<*>)?.mapNotNull { (it as? Map<*, *>)?.let { m -> num(m["id"]).toInt() to num(m["amount"]).toInt() } } ?: emptyList()

    /** A character from its save (data/players/<name>.json). */
    fun saved(f: File): Char? = try {
        val d = core.tools.LegacyNames.upgradeSave(JSONValue.parse(f.readText()) as org.json.simple.JSONObject)
        val n = Skills.SKILL_NAME.size
        val levels = IntArray(n) { 1 }
        val xp = DoubleArray(n)
        for (s in (d["skills"] as? List<*>) ?: emptyList<Any>()) {
            val m = s as? Map<*, *> ?: continue
            val i = num(m["id"]).toInt()
            if (i in 0 until n) { levels[i] = num(m["static"]).toInt(); xp[i] = num(m["experience"]) }
        }
        val core = d["core_data"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val bank = items(core["bank"])
        val loc = core["location"]?.toString()?.split(",")?.map { it.trim().toIntOrNull() ?: 0 } ?: listOf(0, 0, 0)
        val attrs = (d["attributes"] as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.associate { it["key"].toString() to it["value"] }
        val played = num(attrs["academy:played-s"]).toLong()
        val skillSeconds = LongArray(n) { num(attrs["academy:skill-ms:$it"]).toLong() / 1000 }
        Char(f.nameWithoutExtension, false, levels, xp, items(core["equipment"]).map { it.first }, items(core["inventory"]) + bank, bank, 516,
            num((d["quests"] as? Map<*, *>)?.get("points")).toInt(), loc.getOrElse(0) { 0 }, loc.getOrElse(1) { 0 }, loc.getOrElse(2) { 0 },
            if (kind(f.nameWithoutExtension) == "resident") Actor.RESIDENT else Actor.PERSON, items(core["equipment"]),
            set(d, Profiles.BANK_PRIVATE), played, skillSeconds, num(d["ironManMode"]) > 0, set(d, Profiles.STAFF_SET),
            num(d["ironManMode"]).toInt() == IronmanMode.GROUP.ordinal)
    } catch (e: Exception) { null }

    /** Whether a save holds the boolean attribute [key] set. */
    private fun set(d: Map<*, *>, key: String) =
        (d["attributes"] as? List<*>).orEmpty().any { (it as? Map<*, *>)?.let { a -> a["key"] == key.removePrefix("/save:") && a["value"] == true } == true }

    /** Everyone: online characters read live (on the game thread; the scripted bots too, which have no save), the rest from their saves. */
    fun all(game: (() -> List<Char>) -> List<Char>): List<Char> {
        val online = game { Repository.players.filterNotNull().filter { it.isActive }.map { live(it) } }
        val seen = online.map { it.name }.toSet()
        val saves = File("data/players").listFiles { f -> f.extension == "json" }?.mapNotNull { f -> if (f.nameWithoutExtension in seen) null else savedOnce(f) } ?: emptyList()
        return online + saves
    }

    /** [saved], parsed again only when the file has changed: a world with a thousand accounts parsed 18 MB of saves for
     *  every snapshot. */
    private val parsed = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Char?>>()
    internal fun savedOnce(f: File): Char? {
        val stamp = f.lastModified()
        parsed[f.path]?.let { if (it.first == stamp) return it.second }
        return saved(f).also { parsed[f.path] = stamp to it }
    }

    private const val SNAPSHOT_MS = 30_000L
    private var snapshot: List<Char> = emptyList()
    private var snapshotAt = 0L

    /**
     * Everyone as of the last snapshot, for the hiscores and the map's legend: [all] is run at most once in
     * [SNAPSHOT_MS] however many requests ask, so a request never makes the game thread copy banks or this thread
     * parse every save. A snapshot that fails (the game thread was busy) leaves the last one standing.
     */
    @Synchronized
    fun everyone(game: (() -> List<Char>) -> List<Char>): List<Char> {
        val now = System.currentTimeMillis()
        if (now - snapshotAt >= SNAPSHOT_MS) {
            snapshotAt = now
            snapshot = try { all(game) } catch (e: Exception) { snapshot }
        }
        return snapshot
    }

    fun combat(c: Char): Int {
        fun l(s: Int) = c.levels[s]
        val base = 0.25 * (l(Skills.DEFENCE) + l(Skills.HITPOINTS) + l(Skills.PRAYER) / 2 + l(Skills.SUMMONING) / 2)
        val melee = 0.325 * (l(Skills.ATTACK) + l(Skills.STRENGTH))
        val range = 0.325 * (l(Skills.RANGE) * 3 / 2)
        val mage = 0.325 * (l(Skills.MAGIC) * 3 / 2)
        return (base + maxOf(melee, range, mage)).toInt()
    }

    fun value(id: Int): Long = try { ItemDefinition.forId(id).value.toLong() } catch (e: Exception) { 0L }
    fun itemName(id: Int): String = try { ItemDefinition.forId(id).name } catch (e: Exception) { "item $id" }

    private val TIERS = listOf("bronze", "iron", "steel", "black", "mithril", "adamant", "rune", "dragon")
    fun tier(id: Int): String? { val n = itemName(id).lowercase(); return TIERS.lastOrNull { n.startsWith("$it ") || n.startsWith("${it}_") } }

    private val SLOT_NAMES = linkedMapOf(EquipmentSlot.HEAD to "head", EquipmentSlot.CAPE to "cape", EquipmentSlot.NECK to "neck", EquipmentSlot.WEAPON to "weapon",
        EquipmentSlot.CHEST to "body", EquipmentSlot.SHIELD to "shield", EquipmentSlot.LEGS to "legs", EquipmentSlot.HANDS to "hands", EquipmentSlot.FEET to "feet",
        EquipmentSlot.RING to "ring", EquipmentSlot.AMMO to "ammo")

    /** The best item the character owns for each slot, worn or carried or banked: by tier, then value. With [wornOnly], what it wears. */
    fun gear(c: Char, wornOnly: Boolean = false): List<Map<String, Any?>> {
        val candidates = (c.worn.map { it to true } + (if (wornOnly) emptyList() else c.owned.map { it.first to false })).mapNotNull { (id, worn) -> equipSlot(id)?.let { Triple(it, id, worn) } }
        return SLOT_NAMES.map { (slot, label) ->
            val best = candidates.filter { it.first == slot }.maxWithOrNull(compareBy<Triple<EquipmentSlot, Int, Boolean>> { TIERS.indexOf(tier(it.second)) }.thenBy { value(it.second) }.thenBy { it.third })
            if (best == null) mapOf("slot" to label) else mapOf("slot" to label, "id" to best.second, "name" to itemName(best.second), "worn" to (best.third || best.second in c.worn),
                "tier" to tier(best.second), "value" to value(best.second))
        }
    }

    // ---- snapshots ----
    private val snapDir = File(dir, "snapshots")
    private fun snapFile(day: LocalDate) = File(snapDir, "$day.json")

    /** Today's snapshot (written from [chars] the first time today), as name -> {total, xp: {skill: xp}}. */
    fun today(chars: List<Char>): Map<String, Map<*, *>> {
        val f = snapFile(LocalDate.now())
        if (!f.isFile) try {
            snapDir.mkdirs()
            f.writeText(JSONValue.toJSONString(chars.filter { it.actor != Actor.BOT }.associate { c -> c.name to mapOf("total" to c.levels.sum(), "xp" to SKILLS.indices.associate { SKILLS[it] to c.xp[it] }) }))
        } catch (_: Exception) {}
        return read(f)
    }

    @Suppress("UNCHECKED_CAST")
    private fun read(f: File): Map<String, Map<*, *>> = try { if (f.isFile) JSONValue.parse(f.readText()) as Map<String, Map<*, *>> else emptyMap() } catch (e: Exception) { emptyMap() }

    private fun xpOf(snap: Map<*, *>?, skill: String) = num((snap?.get("xp") as? Map<*, *>)?.get(skill))

    /** /api/hiscores/history?name=&days=7: the daily snapshots of one character. */
    fun history(name: String, days: Int): List<Map<String, Any?>> = (days - 1 downTo 0).mapNotNull { back ->
        val day = LocalDate.now().minusDays(back.toLong())
        read(snapFile(day))[name]?.let { mapOf("at" to day.toString(), "total" to it["total"], "xp" to it["xp"]) }
    }

    /** What a hiscores row says only to the operator: the bank and where the character is (and its gear lists only what it wears). */
    private val PRIVATE = setOf("bankValue", "bankTop", "bankTopCount", "used", "capacity", "x", "y", "z")

    private val grids = java.util.concurrent.ConcurrentHashMap<Boolean, Pair<List<Char>, Map<String, Any?>>>()

    /** /api/hiscores/grid as served: [grid] is built once per [everyone] snapshot (at most every [SNAPSHOT_MS]) for
     *  each of the public and the operator's view, so a page polling it does not reread the snapshots and the day's lines. */
    fun gridOf(chars: List<Char>, full: Boolean): Map<String, Any?> {
        grids[full]?.let { (of, grid) -> if (of === chars) return grid }
        return grid(chars, full).also { grids[full] = chars to it }
    }

    /** /api/hiscores/grid; without [full] (anyone asking) a row has no bank, position or banked gear, and no "richest" record. */
    fun grid(chars: List<Char>, full: Boolean = true): Map<String, Any?> {
        val snap = today(chars)
        val week = read(snapFile(LocalDate.now().minusDays(7)))
        val rows = chars.map { c ->
            val s = snap[c.name]
            val byCopilot = platform.agent.Copilot.xp(c.name)
            val skills = SKILLS.indices.associate { i -> SKILLS[i] to mapOf("level" to c.levels[i], "xp" to c.xp[i].toLong(), "today" to (c.xp[i] - xpOf(s, SKILLS[i])).toLong().coerceAtLeast(0),
                "copilotXp" to byCopilot[i].toLong()) }
            val bankItems = c.bank.map { (id, n) -> mapOf("id" to id, "name" to itemName(id), "count" to n, "value" to value(id) * n) }
            val gear = gear(c, wornOnly = !full)
            mapOf(
                "username" to c.name, "kind" to kind(c.name), "actor" to c.actor, "owner" to owner(c.name), "online" to c.online, "skills" to skills,
                "arena" to platform.rl.Duel.arenaName(c.name), // the RL arena's fighters: rl_ names and the gallery's champions
                "total" to c.levels.sum(), "combat" to combat(c), "bankValue" to bankItems.sumOf { it["value"] as Long }, "questPoints" to c.questPoints,
                "xpToday" to (if (s == null) 0L else SKILLS.indices.sumOf { (c.xp[it] - xpOf(s, SKILLS[it])).coerceAtLeast(0.0) }.toLong()),
                "xpWeek" to (week[c.name]?.let { w -> SKILLS.indices.sumOf { (c.xp[it] - xpOf(w, SKILLS[it])).coerceAtLeast(0.0) }.toLong() }),
                "gear" to gear, "gearValue" to gear.filter { it["worn"] == true }.sumOf { (it["value"] as? Long) ?: 0L },
                "bankTop" to bankItems.sortedByDescending { it["value"] as Long }.take(8),
                "bankTopCount" to bankItems.sortedByDescending { it["count"] as Int }.take(8),
                "used" to c.bank.size, "capacity" to c.capacity, "fights" to Fights.stats(c.name), "x" to c.x, "y" to c.y, "z" to c.z,
                // how much of this account's play was an agent's (rule M7): anyone may see it
                "copilotSeconds" to platform.agent.Copilot.seconds(c.name),
                // and how much of its progress: the XP gained while a co-pilot held the controls, in all and (above) per skill
                "copilotXp" to byCopilot.sum().toLong(), "xp" to c.xp.sum().toLong(),
            ).let { row -> if (full) row else row - PRIVATE }
        }
        // the records are among accounts: a scripted bot holds none (rule A2)
        val ranked = rows.filter { it["actor"] != Actor.BOT }
        fun best(key: String) = ranked.maxByOrNull { (it[key] as? Number)?.toLong() ?: 0L }?.let { mapOf("name" to it["username"], "value" to it[key]) }
        val deaths = Lines.since(0).filter { it["event"] == "died" && LocalDate.now().toString() == java.time.Instant.ofEpochMilli(it["at"] as Long).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString() }
        return mapOf(
            "at" to System.currentTimeMillis(), "skillNames" to SKILLS, "rows" to rows, "copilotXpSince" to platform.agent.Copilot.xpSince,
            "records" to mapOf(
                "highestTotal" to best("total"), "richest" to (if (full) best("bankValue") else null), "mostXpToday" to best("xpToday"),
                "deathsToday" to mapOf("value" to deaths.size, "names" to deaths.map { it["who"] }.distinct()),
                "fastestWeek" to best("xpWeek"), "mostQuests" to best("questPoints"), "bestGear" to best("gearValue"),
                "mostDuelsWon" to ranked.filter { it["fights"] != null }.maxByOrNull { ((it["fights"] as Map<*, *>)["won"] as? Number)?.toInt() ?: 0 }?.let { mapOf("name" to it["username"], "value" to (it["fights"] as Map<*, *>)["won"]) },
            ),
        )
    }

    /** /api/characters: the legend's list. */
    fun characters(chars: List<Char>, roster: List<Map<String, Any?>>): List<Map<String, Any?>> = chars.map { c ->
        val r = roster.firstOrNull { it["username"] == c.name }
        mapOf("username" to c.name, "kind" to kind(c.name), "actor" to c.actor, "owner" to owner(c.name), "online" to c.online, "x" to c.x, "y" to c.y, "z" to c.z,
            "objective" to Live.objectives[c.name], "combat" to r?.get("combat"), "total" to c.levels.sum())
    }.sortedWith(compareBy<Map<String, Any?>> { it["kind"] != "resident" }.thenBy { it["online"] != true }.thenBy { it["username"] as String })
}

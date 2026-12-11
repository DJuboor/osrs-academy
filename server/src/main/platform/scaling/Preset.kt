package platform.scaling

import com.moandjiezana.toml.Toml
import core.ServerConstants
import core.api.log
import core.tools.Log
import org.json.simple.JSONValue
import org.json.simple.parser.JSONParser
import java.io.File

/**
 * The world's preset (server/data/academy/presets.json): a named table of dials in data/academy/presets.json, chosen by world.preset,
 * any dial overridden by its own key under [world]. The owner can choose instead from the client's settings screen
 * ([save], through /api/world/preset): that choice is kept in data/academy/world-preset.json, survives redeploys and wins
 * over the config and the TICK_MS environment. [apply] sets the engine's settings at startup; world_info reports it.
 */
object Preset {
    var name = ""; private set
    /** Every dial's value in force. */
    var dials: Map<String, Any> = emptyMap(); private set

    /** A short sum of the dials' values (sorted by name): two records with the same one were made on the same rates. A
     *  preset's name is not enough: its values change (Express's skill_xp). */
    val fingerprint: String get() = java.security.MessageDigest.getInstance("SHA-256")
        .digest(dials.toSortedMap().entries.joinToString(";") { (k, v) -> "$k=$v" }.toByteArray())
        .joinToString("") { "%02x".format(it) }.take(12)
    /** The dials set to something other than the preset's value. */
    var overrides: Map<String, Any> = emptyMap(); private set
    /** Dials in the table the world doesn't use yet (live false): their values are the plan. */
    var planned: List<String> = emptyList(); private set
    /** Where the preset in force came from: "config" (the world's conf) or "owner" (the settings screen). */
    var source = "config"; private set

    /** The minigame switches an owner may set per world (the world's config keys under [world]), each read at start. */
    val FLAGS = linkedMapOf("enable_castle_wars" to "Castle Wars", "enable_stealing_creation" to "Stealing Creation",
        "enable_fist_of_guthix" to "Fist of Guthix", "minigame_bots" to "Minigame bots", "minigames_solo" to "A game starts with one player")
    /** The owner's saved switches as this start read them: each beats the world's config. */
    private var ownerFlags: Map<String, Boolean> = emptyMap()

    /** A minigame switch's value: the owner's saved one, else the world's config ([conf]), else [default]. */
    fun flag(key: String, conf: Toml?, default: Boolean): Boolean = ownerFlags[key] ?: conf?.getBoolean("world.$key", default) ?: default

    private val ownerFile get() = File(ServerConstants.DATA_PATH, "academy/world-preset.json")

    /** The table: {default, dials: {key: {label, unit, live, about}}, presets: {name: {label, about, dials}}}. */
    fun table(file: File = File(ServerConstants.DATA_PATH, "academy/presets.json")): Map<*, *> =
        file.reader().use { JSONParser().parse(it, ordered) } as Map<*, *>

    /** Objects keep the file's key order (the settings screen lists presets and dials as the table does). */
    private val ordered = object : org.json.simple.parser.ContainerFactory {
        override fun createObjectContainer(): MutableMap<Any?, Any?> = LinkedHashMap()
        override fun creatArrayContainer(): MutableList<Any?> = ArrayList()
    }

    /** The owner's saved choice, {preset, overrides}, if there is one. */
    fun owner(): Map<*, *>? = ownerFile.takeIf { it.exists() }?.reader()?.use { JSONParser().parse(it) as Map<*, *> }

    /** Choose the preset (the owner's, else [conf]'s, else the table's default), apply its overrides, set the engine's settings. */
    fun apply(conf: Toml, table: Map<*, *> = table()) {
        val presets = table["presets"] as Map<*, *>
        val owner = owner()
        source = if (owner != null) "owner" else "config"
        ownerFlags = (owner?.get("flags") as? Map<*, *>).orEmpty().filter { it.key in FLAGS && it.value is Boolean }.entries.associate { it.key.toString() to it.value as Boolean }
        name = owner?.get("preset")?.toString() ?: conf.getString("world.preset", table["default"] as String)
        val base = ((presets[name] ?: error("world.preset: no preset \"$name\"; the table has ${presets.keys}")) as Map<*, *>)["dials"] as Map<*, *>
        val defs = table["dials"] as Map<*, *>
        val ownerSet = owner?.get("overrides") as? Map<*, *>
        val out = LinkedHashMap<String, Any>()
        val over = LinkedHashMap<String, Any>()
        for (k in defs.keys.map { it.toString() }) {
            val preset = base[k]!!
            // the owner's choice stands alone; else the tick may come from the environment (TICK_MS, as the academy's deploy
            // sets it), which beats the config
            val set: Any? = if (owner != null) ownerSet?.get(k)
                else (if (k == "tick_ms") System.getenv("TICK_MS")?.toLong() else null) ?: conf.getTable("world")?.toMap()?.get(k)
            val value = set ?: preset
            out[k] = value
            if (set != null && !same(set, preset)) over[k] = set
        }
        dials = out
        overrides = over
        planned = defs.filter { (it.value as Map<*, *>)["live"] == false }.keys.map { it.toString() }
        ServerConstants.TICK_MS = long("tick_ms")
        lent = null
        engine()
        log(Preset::class.java, Log.INFO, "preset $name from the $source${if (over.isEmpty()) "" else ", overriding $over"}")
    }

    /** The engine's settings the dials hold, but the tick (set once, at startup). */
    private fun engine() {
        ServerConstants.XP_MULTIPLIER = double("xp_multiplier")
        ServerConstants.XP_CURVE_DIVISOR = double("xp_curve_divisor")
        ServerConstants.SKILL_SUCCESS_MULTIPLIER = double("skill_success_multiplier")
        ServerConstants.RANDOM_EVENTS = dials["random_events"] as Boolean
        ServerConstants.HOURS_TO_MAX = double("hours_to_max")
    }

    /** The world's own name, dials and overrides while [lend] has another world's in force. */
    private var lent: Triple<String, Map<String, Any>, Map<String, Any>>? = null

    /**
     * Another world's dials in force until [unlend] (a fixtures world only: the caller checks): [preset] by name with
     * [overrides], the tick kept. A bug report's replay on the dev world runs on the dials of the world it was filed
     * on (deploy/issues/bugs.py), and everyone on the world has them meanwhile; what reads a dial once at startup keeps
     * the world's own.
     */
    fun lend(preset: String, overrides: Map<*, *>, table: Map<*, *> = table()) {
        val base = (((table["presets"] as Map<*, *>)[preset] as? Map<*, *>)?.get("dials") as? Map<*, *>)
            ?: throw IllegalArgumentException("no preset \"$preset\"")
        if (lent == null) lent = Triple(name, dials, this.overrides)
        val tick = dials["tick_ms"]!!
        dials = (table["dials"] as Map<*, *>).keys.associate { k -> k.toString() to (if (k == "tick_ms") tick else overrides[k] ?: base[k]!!) }
        this.overrides = overrides.filterKeys { it != "tick_ms" }.entries.associate { it.key.toString() to it.value!! }
        name = preset
        engine()
        log(Preset::class.java, Log.INFO, "dials lent: $preset${if (overrides.isEmpty()) "" else ", overriding $overrides"}")
    }

    /** The world's own dials back after [lend]; false when none were lent. */
    fun unlend(): Boolean {
        val (n, d, o) = lent ?: return false
        name = n; dials = d; overrides = o; lent = null
        engine()
        log(Preset::class.java, Log.INFO, "dials back to $n")
        return true
    }

    /**
     * The owner's choice, kept for the next start: [preset] by name and [overrides] by dial key, each of the dial's type
     * (number or true/false). Overrides equal to the preset's value are dropped. [flags], the minigame switches ([FLAGS]),
     * replace the saved ones; null keeps them. Returns what was saved; throws IllegalArgumentException naming what's wrong.
     */
    fun save(preset: String, overrides: Map<*, *>, table: Map<*, *> = table(), flags: Map<*, *>? = null): Map<String, Any> {
        val presets = table["presets"] as Map<*, *>
        val base = ((presets[preset] as? Map<*, *>)?.get("dials") as? Map<*, *>)
            ?: throw IllegalArgumentException("no preset \"$preset\"; the table has ${presets.keys}")
        val kept = LinkedHashMap<String, Any>()
        for ((k, v) in overrides) {
            val was = base[k] ?: throw IllegalArgumentException("no dial \"$k\"")
            val ok = if (was is Boolean) v is Boolean else v is Number
            if (!ok) throw IllegalArgumentException("$k: a ${if (was is Boolean) "true or false" else "number"}, not $v")
            if (!same(v!!, was)) kept[k.toString()] = v
        }
        (kept["tick_ms"] as? Number)?.let { if (it.toLong() !in 20..600) throw IllegalArgumentException("tick_ms: 20 to 600") }
        for ((k, v) in flags.orEmpty()) {
            if (k !in FLAGS) throw IllegalArgumentException("no minigame switch \"$k\"")
            if (v !is Boolean) throw IllegalArgumentException("$k: true or false, not $v")
        }
        val switches = flags ?: (owner()?.get("flags") as? Map<*, *>).orEmpty()
        val saved = linkedMapOf<String, Any>("preset" to preset, "overrides" to kept)
        if (switches.isNotEmpty()) saved["flags"] = switches
        ownerFile.parentFile.mkdirs()
        ownerFile.writeText(JSONValue.toJSONString(saved))
        log(Preset::class.java, Log.INFO, "owner chose preset $preset${if (kept.isEmpty()) "" else ", overriding $kept"}, from the next start")
        return saved
    }

    /** Forget the owner's choice (tests; a fresh season), so the config decides again from the next start. */
    fun forget() { ownerFile.delete() }

    fun double(k: String) = (dials[k] as Number).toDouble()
    fun long(k: String) = (dials[k] as Number).toLong()

    private fun same(a: Any, b: Any) = if (a is Number && b is Number) a.toDouble() == b.toDouble() else a == b
}

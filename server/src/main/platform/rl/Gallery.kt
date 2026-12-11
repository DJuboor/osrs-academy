package platform.rl

import core.game.world.map.Location
import java.io.File

/**
 * The champions' gallery (in a row on a wall of the lobby, so a player picks
 * their challenge): the arena's champions stand on a row of tiles along a wall of the Duel Arena's
 * lobby, one stretch a kit, weakest to strongest; each goes by a short real first name and says "<Kit> · <rating>".
 */
object Gallery {
    /** The champions' names: short real first names, no digits, at most 12 characters, none a resident's (bram, flint,
     *  pip, rook, thorn, wren). A hand-made list of common given names; the live world's fixture guard holds an
     *  environment character to these (or rl_ names: Duel.arenaName). */
    val NAMES: List<String> = listOf(
        "Alma", "Bruno", "Cora", "Greta", "Hugo", "Ines", "Anton", "Beatrix", "Carmen", "Dario", "Edith", "Felix",
        "Gemma", "Henrik", "Ida", "Jonas", "Kira", "Lars", "Maren", "Nico", "Olga", "Pablo", "Quentin", "Rosa",
        "Stefan", "Tilda", "Ugo", "Vera", "Walter", "Xenia", "Yusuf", "Zora", "Ada", "Basil", "Clara", "Dmitri",
        "Elsa", "Fabio", "Gustav", "Hana", "Igor", "Jana", "Karl", "Lena", "Milo", "Nadia", "Oskar", "Petra",
        "Rafael", "Sofia", "Tomas", "Ulla", "Viktor", "Wanda", "Yara", "Zeno", "Amos", "Bianca", "Cyril", "Dora",
        "Emil", "Freya", "Gideon", "Helga", "Ivo", "Judit", "Konrad", "Lotte", "Marco", "Nora", "Otto", "Paula",
        "Rolf", "Selma", "Teo", "Una", "Vito", "Wilma", "Arne", "Berta", "Cesar", "Dagny", "Enzo", "Frida",
        "Goran", "Hilde", "Ilse", "Jorge", "Katya", "Linus", "Mira", "Nils", "Piet", "Ruth", "Sven", "Tove",
        "Vilma", "Yves", "Zita", "Agnes")

    private val LISTED = NAMES.map { it.lowercase() }.toSet()

    /** Whether [name] (an account name, any case, spaces or underscores) is one of [NAMES]. */
    fun listed(name: String): Boolean = name.lowercase() in LISTED

    /** The names to try for [task]'s checkpoint [checkpoint], in order: from a stable hash of the two (String.hashCode
     *  is fixed by the language, so the same version gets the same name after a restart), then each next one. */
    fun names(task: String, checkpoint: String): List<String> {
        val start = Math.floorMod("$task/$checkpoint".hashCode(), NAMES.size)
        return List(NAMES.size) { NAMES[(start + it) % NAMES.size].lowercase() }
    }

    /** The kits as lists name them (pure, tribrid, NH, main): main has its stretch of the row before it has a task. */
    val KITS = listOf("duel_pure", "duel_tribrid", "duel_nh", "duel_main")

    /** What a kit is called on its champions' labels. */
    fun kit(task: String): String = when (task) {
        "duel_pure" -> "Pure"; "duel_tribrid" -> "Tribrid"; "duel_nh" -> "NH"; "duel_main" -> "Main"
        else -> task.removePrefix("duel_").replaceFirstChar { it.uppercase() }
    }

    /** The stretch a champion of [task] stands in: its task's, or for a mixed-build task's champion fixed to [kit]
     *  (pure, tribrid, nh, main: env_reset kit) that kit's (duel_pure, ...). What its label, spot and name go by. */
    fun stretch(task: String, kit: String?): String = kit?.let { "duel_$it" } ?: task

    /** How many champions a kit's stretch holds. */
    const val PER_KIT = 4

    /** The kits' stretches in the row's order, from its south-west end: main up the lobby building's west wall, then
     *  pure, tribrid and NH along its north wall. */
    val ROW_ORDER = listOf("duel_main", "duel_pure", "duel_tribrid", "duel_nh")

    /**
     * The row, read from the map's collision (the lobby building is x 3355-3381, y 3267-3279): up the inside of the
     * west wall on x 3356 (y 3270-3276), then along the inside of the north wall on y 3278, where every other tile
     * (x 3361-3375 odd) is blocked and the champions stand in the gaps between (x 3356-3378 even). Two tiles apart,
     * facing into the lobby; within a stretch the weakest is first, so along the north wall strength rises west to east.
     */
    private val ROW: List<Location> = (3270..3276 step 2).map { Location.create(3356, it, 0) } +
        (3356..3378 step 2).map { Location.create(it, 3278, 0) }

    /** Where [task]'s champion at [index] (0 the weakest) stands. A task not in the row stands in pure's stretch; an
     *  index past its stretch at the stretch's last tile. */
    fun spot(task: String, index: Int): Location =
        ROW[ROW_ORDER.indexOf(task).let { if (it < 0) 1 else it } * PER_KIT + index.coerceIn(0, PER_KIT - 1)]

    /** A champion's label: "<Kit> · <rating>" (e.g. "Tribrid · 1505"), the rating its ladder gives it now ([ladder]:
     *  "<run>:<entrant>", the arena's run folder and the checkpoint's name on its ladder; "<run>:<entrant>@<kit>" for a
     *  mixed-build run's champion in one kit: its rating in that kit, else its run's), "<Kit>" alone when unrated.
     *  With [tier] (its place's difficulty tier on the wall, rs_rl.arena: Novice, Adept, Expert, Champion) leading:
     *  "Novice Tribrid · 612". */
    fun label(task: String, ladder: String?, tier: String? = null): String =
        (tier?.let { "$it " } ?: "") + kit(task) + (ladder?.let { rating(it) }?.let { " · $it" } ?: "")

    private val RUN = Regex("[A-Za-z0-9._-]{1,64}")
    private class Read(val modified: Long, val elo: Map<String, Int>)
    private val read = java.util.concurrent.ConcurrentHashMap<String, Read>()

    /** [ladder]'s rating, read from <run>/ladder.json again whenever the arena has written it since. A mixed-build
     *  run's ladder also rates each entrant in each kit (its row's `kits`: {kit: {elo, games}}), read as "<entrant>@<kit>". */
    fun rating(ladder: String): Int? {
        val run = ladder.substringBefore(':'); val entrant = ladder.substringAfter(':', "")
        if (!RUN.matches(run) || entrant.isEmpty()) return null
        val f = File(platform.live.Arena.root, "$run/ladder.json")
        if (!f.isFile) return null
        val m = f.lastModified()
        val r = read[run]?.takeIf { it.modified == m } ?: try {
            val rows = ((org.json.simple.JSONValue.parse(f.readText()) as Map<*, *>)["entrants"] as List<*>).map { it as Map<*, *> }
            fun elo(v: Any?) = (v as Number).toDouble().let(Math::round).toInt()
            Read(m, rows.associate { it["name"].toString() to elo(it["elo"]) } + rows.flatMap { r ->
                (r["kits"] as? Map<*, *>).orEmpty().map { (k, v) -> "${r["name"]}@$k" to elo((v as Map<*, *>)["elo"]) } })
        } catch (_: Exception) { return null }
        read[run] = r
        return r.elo[entrant] ?: r.elo[entrant.substringBefore('@')]
    }
}

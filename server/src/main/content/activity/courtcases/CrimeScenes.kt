package content.activity.courtcases

import core.api.*
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion

/**
 * The four cases a crime scene viewing orb shows (Party Pete's, Ernest's, H.A.M.'s and the Gravedigger's): the player
 * stands in their own copy of the place (Falador's Party Room, Draynor Manor's top floor, the H.A.M. hideout, Leo's
 * graveyard) with 634's scene locs (45140-45179) where its transcripts put them, and investigates with the magnifying
 * glass: each thing plays the transcript's "Using magnifying glass on ..." section and is remembered for the trial
 * ([CourtCases.find]); a print found opens the fingerprint match. 634 placed these scenes on squares no archived key
 * opens, so the tiles are ours, laid by the transcripts' words.
 */
object CrimeScenes {
    private const val REGION = "court:scene"
    private const val BACK = "/save:court:scene-back"
    private const val AT = "court:scene-print"
    const val PROFESSION = "court:profession"
    const val BAT = 21608
    private const val LOGOUT = "court-scene"

    /** A loc the scene adds: [replaces] the one on its tile, if any. */
    class Put(val id: Int, val x: Int, val y: Int, val type: Int = 10, val rot: Int = 0, val replaces: Boolean = false)
    class Person(val id: Int, val x: Int, val y: Int, val dir: Direction = Direction.SOUTH)
    /** A thing the glass finds: its section, what it marks found, and the print it shows (if any). */
    class Clue(val section: String, val found: String? = null, val print: CourtInterfaces.Report? = null)

    class Scene(val case: Int, val region: Int, val z: Int, val start: Pair<Int, Int>, val locs: List<Put>, val people: List<Person>,
                val clues: (Node) -> Clue?)

    private const val G = "Using magnifying glass on "
    private const val MG = "Using Magnifying glass on "

    private val GRAVES = 45140..45144
    private val GRAVESTONES = 12716..12720
    private val PROFESSIONS = listOf("woodcutting", "farming", "mining", "cooking", "pottery")

    val SCENES: Map<Int, Scene> = mapOf(
        8 to Scene(8, 12084, 0, 3046 to 3376,
            listOf(Put(45166, 3054, 3376, rot = 1, replaces = true), Put(45165, 3054, 3378, rot = 3, replaces = true),
                Put(45163, 3058, 3379, replaces = true), Put(45167, 3045, 3379), Put(45168, 3047, 3380), Put(45169, 3041, 3374),
                Put(45170, 3042, 3377), Put(45171, 3044, 3381), Put(45172, 3049, 3376), Put(45173, 3050, 3380),
                Put(45174, 3043, 3374), Put(45175, 3050, 3383), Put(45176, 3040, 3382), Put(45177, 3047, 3383)),
            listOf(Person(14467, 3041, 3368))) { node ->
            when {
                node.id == 45167 -> Clue("${MG}the Magical amplifier", "amplifier", CourtInterfaces.Report(listOf("Megan", "Party Pete", "Ikis Krum"), 5, 2))
                node.id in 45168..45177 || node.id == 14467 -> Clue("${MG}Frozen party members or Party Pete")
                else -> Clue("${MG}various items in the scene")
            }
        },
        9 to Scene(9, 12340, 2, 3110 to 3367,
            listOf(Put(45151, 3110, 3362, replaces = true), Put(45149, 3112, 3369), Put(45150, 3109, 3366, type = 22)),
            emptyList()) { node ->
            when (node.id) {
                45149 -> Clue("${MG}the Sack", "fingerprints", CourtInterfaces.Report(listOf("Ernest", "Professor Oddenstein", "Veronica"), 8, 1))
                45150 -> Clue("${MG}the Feather", "feather")
                in 45151..45155 -> Clue("${MG}the Strange machine", "pouletmorph machine")
                else -> Clue("${MG}various items in the scene")
            }
        },
        12 to Scene(12, 12694, 0, 3171 to 9623,
            listOf(Put(45159, 3171, 9621, type = 0, rot = 1, replaces = true), Put(45158, 3170, 9625, type = 22)),
            listOf(Person(14422, 3172, 9617, Direction.NORTH), Person(14423, 3169, 9624), Person(14460, 3167, 9626, Direction.EAST),
                Person(14425, 3174, 9624, Direction.WEST))) { node ->
            when {
                node.id == 45158 -> Clue("${G}purchase receipt", "receipt")
                node.id == 14423 -> Clue("${G}Vidar Ilknot", "jade", CourtInterfaces.Report(listOf("Vidar Ilknot", "Gamdin", "H.A.M. member"), 9, 1))
                node.id == 14422 -> Clue("${G}Gamdin", "gamdin")
                node.id == 14460 || node.id == 14424 -> Clue("${G}H.A.M. member")
                node.id == 14425 -> Clue("${G}H.A.M. guard")
                node.id == 45159 -> Clue("${G}the door")
                node.name.equals("Fire", true) || node.name.equals("Brazier", true) -> Clue("${G}the brazier")
                node.location.y < 9622 -> Clue("${G}anything in the cell except Gamdin")
                else -> Clue("${G}anything beyond the door")
            }
        },
        16 to Scene(16, 7758, 0, 1928 to 5002,
            (0..4).map { Put(45140 + it, intArrayOf(1924, 1926, 1928, 1930, 1932)[it], intArrayOf(4996, 4999, 4996, 4999, 4996)[it], replaces = true) } +
                Put(45145, 1927, 5004, replaces = true),
            emptyList()) { node ->
            when {
                node.id in GRAVESTONES -> Clue("${G}gravestone", "gravestone", CourtInterfaces.Report(listOf("Leo"), 2, -1))
                node.id in GRAVES -> Clue("${G}coffin", "coffin")
                node.id == 45145 -> Clue("${G}mausoleum", "mausoleum", CourtInterfaces.Report(listOf("Leo"), 2, 0))
                node.name.contains("stump", true) -> Clue("${G}tree stump")
                node.name.contains("tree", true) -> Clue("${G}dead tree")
                else -> null
            }
        },
    )

    fun region(player: Player): DynamicRegion? = getAttribute<DynamicRegion?>(player, REGION, null)
    fun scene(player: Player): Scene? = region(player)?.let { CourtCases.current(player)?.let { c -> SCENES[c.id] } }
    fun inScene(player: Player) = region(player)?.let { player.location.regionId == it.id } == true

    private fun local(region: DynamicRegion, x: Int, y: Int, z: Int): Location = region.baseLocation.transform(x and 63, y and 63, z)

    /** Into the case's scene, in a copy of its place: the orb's "View". */
    fun enter(player: Player) {
        val case = CourtCases.current(player) ?: return
        val scene = SCENES[case.id] ?: return
        if (region(player) == null) setAttribute(player, BACK, player.location)
        clear(player)
        val region = DynamicRegion.create(scene.region)
        setAttribute(player, REGION, region)
        for (put in scene.locs) {
            val at = local(region, put.x, put.y, scene.z)
            val old = if (put.replaces) getScenery(at) else null
            if (old != null) { removeScenery(old); addScenery(Scenery(put.id, at, old.type, old.rotation)) }
            else addScenery(Scenery(put.id, at, put.type, put.rot))
        }
        for (person in scene.people) {
            val npc = NPC(person.id, local(region, person.x, person.y, scene.z))
            region.NPCs.add(npc)
            npc.isRespawn = false; npc.isWalks = false; npc.direction = person.dir
            npc.init()
        }
        if (case.id == 8 && !inInventory(player, BAT)) addItemOrDrop(player, BAT)
        registerLogoutListener(player, LOGOUT) { p -> getAttribute<Location?>(p, BACK, null)?.let { p.location = it }; clear(p) }
        teleport(player, local(region, scene.start.first, scene.start.second, scene.z))
    }

    /** Out of the scene, back where the orb was looked into: the orb's "End-viewing". */
    fun leave(player: Player) {
        val back = getAttribute<Location?>(player, BACK, null)
        clear(player)
        if (back != null) teleport(player, back)
    }

    private fun clear(player: Player) {
        clearLogoutListener(player, LOGOUT)
        while (removeItem(player, BAT)) Unit
        val region = region(player) ?: return
        removeAttribute(player, REGION)
        region.clear()
    }

    /** The print the last thing the glass found shows. */
    fun prints(player: Player): CourtInterfaces.Report? = getAttribute<CourtInterfaces.Report?>(player, AT, null)

    /** The magnifying glass on [node] in the scene. */
    fun glass(player: Player, node: Node): Boolean {
        val scene = scene(player) ?: return false
        if (!inScene(player)) return false
        val case = CourtCases.current(player) ?: return false
        val clue = scene.clues(node) ?: run { sendMessage(player, "Nothing interesting happens."); return true }
        clue.found?.let { CourtCases.find(player, it) }
        if (node.id in GRAVES) setAttribute(player, PROFESSION, PROFESSIONS[node.id - GRAVES.first])
        if (clue.print != null) setAttribute(player, AT, clue.print) else removeAttribute(player, AT)
        val key = CourtTalk.section(case, clue.section) ?: run { sendMessage(player, "Nothing interesting happens."); return true }
        CourtTalk.play(player, key, if (node is NPC) node.id else CourtCases.CLERK)
        return true
    }

    /** A scene's own words for its other options: reading a gravestone, investigating a grave or the sack. */
    fun operate(player: Player, node: Node, option: String): Boolean {
        if (!inScene(player)) return false
        val case = CourtCases.current(player) ?: return false
        val path = when {
            node.id in GRAVESTONES -> "Read gravestone"
            node.id in GRAVES -> "Investigate grave"
            node.id == 45149 -> "Investigating the Sack"
            node.id == 45150 -> return sendMessage(player, "It's a feather. Better use the magnifying glass on it.").let { true }
            node.id in 45151..45155 -> return sendMessage(player, "It's a strange machine. Better use the magnifying glass on it.").let { true }
            node is NPC -> "Talk to ${node.name}"
            else -> return false
        }
        val key = CourtTalk.section(case, path)
        if (key == null) {
            if (node is NPC) sendMessage(player, "I don't think I can talk to them, as they're just a reflection of reality.") else return false
            return true
        }
        CourtTalk.play(player, key, if (node is NPC) node.id else CourtCases.CLERK)
        return true
    }

    /** The bat in a box's reading: loud anywhere at the party, quiet in Ikis Krum's house south of it. */
    fun bat(player: Player) {
        val case = CourtCases.current(player)
        if (case?.id != 8 || !inScene(player)) return sendMessage(player, "The bat is asleep.")
        val region = region(player) ?: return
        val x = player.location.x - region.baseLocation.x; val y = player.location.y - region.baseLocation.y
        val inHouse = y in (3366 and 63)..(3369 and 63) && x in (3036 and 63)..(3049 and 63)
        val key = CourtTalk.section(case, if (inHouse) "Get-reading Bat in a box in Ikis Krum's house" else "Get-reading Bat in a box next to the Magical amplifier, or anywhere else in the Party Room")
        if (key != null) CourtTalk.play(player, key, CourtCases.CLERK)
    }
}

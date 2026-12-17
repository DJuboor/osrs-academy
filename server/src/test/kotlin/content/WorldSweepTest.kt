package content

import MockPlayer
import MockSession
import TestUtils
import core.cache.def.impl.SceneryDefinition
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.system.config.NPCSpawner
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.net.packet.PacketProcessor
import core.net.packet.PacketWriteQueue
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tests.MapSquares
import java.io.ByteArrayOutputStream
import java.io.PrintStream

/**
 * Rules the world above Daemonheim keeps, checked by clicking: every option of every loc on the map and every npc that
 * stands somewhere answers with more than "Nothing interesting happens.", throws nothing, and where it takes the player,
 * they can stand; a climb has a way back. `-Dsweep=1` clicks one of each kind everywhere and lists what it finds in
 * target/world-*.txt (40 minutes, 0.14 s a click); the gate, some of Lumbridge's and Varrock's.
 */
class WorldSweepTest {
    companion object { init { Sweep.boot() } }

    /** Where people are: a finding nearer one of these is listed first. */
    private val busy = listOf(3222 to 3218, 3212 to 3428, 3165 to 3487, 2965 to 3380, 3093 to 3244, 3093 to 3494, 3293 to 3180, 2662 to 3305, 2725 to 3485,
        2809 to 3436, 2606 to 3093, 2440 to 3090, 3080 to 3250, 2660 to 2660, 3360 to 3215, 2475 to 5170, 2400 to 3500, 2530 to 3570, 2757 to 3477)
    private fun far(l: Location) = busy.minOf { (x, y) -> maxOf(kotlin.math.abs(l.x - x), kotlin.math.abs((if (l.y > 6400) l.y - 6400 else l.y) - y)) }

    /** No source says what these do: Lumbridge roof's winch, the Duel Arena's walls, Edgeville dungeon's odd wall, Draynor's tree. */
    private val silent = setOf(37336, 3077, 3079, 3082, 3083, 29360, 29362, 31221, 10041)

    private var made = 0
    private fun player(): MockPlayer = TestUtils.getMockPlayer("world-sweep-${made++}", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).also { p ->
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        p.settings.isRunToggled = true
        content.skill.hunter.HunterManager().login(p)
    }

    private fun said(p: Player): List<String> {
        PacketWriteQueue.flush()
        val s = p.details.session as MockSession
        return s.getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1).filter { c -> c in ' '..'~' } }.also { s.clear() }
    }

    private class Click(val said: List<String>, val threw: String?, val at: Location)

    /** [p], stood at [from], clicks [n]'s option [i]; what came of it. */
    private fun click(p: MockPlayer, from: Location, n: Node, i: Int): Click {
        p.interfaceManager.close(); p.interfaceManager.closeChatbox(); p.dialogueInterpreter.close(); p.pulseManager.clear(); p.scripts.reset(); p.unlock()
        p.walkingQueue.reset(); p.skills.lifepoints = 99; p.inventory.clear(); p.properties.teleportLocation = null
        p.location = from; TestUtils.advanceTicks(1, false); said(p)
        val err = System.err; val caught = ByteArrayOutputStream()
        System.setErr(PrintStream(caught, true))
        try {
            when (n) {
                is Scenery -> PacketProcessor.enqueue(Packet.SceneryAction(p, i, n.id, n.location.x, n.location.y))
                else -> PacketProcessor.enqueue(Packet.NpcAction(p, i, (n as NPC).clientIndex))
            }
            TestUtils.advanceTicks(3, false)
            var t = 0
            while (t++ < 12 && (p.walkingQueue.isMoving || p.pulseManager.hasPulseRunning() || p.locks.isMovementLocked || p.properties.teleportLocation != null)) TestUtils.advanceTicks(1, false)
        } catch (e: Throwable) { e.printStackTrace() } finally { System.setErr(err) }
        val trace = caught.toString()
        val threw = trace.lines().firstOrNull { "Exception" in it || "Error" in it && "at " !in it }?.let { l -> l.trim().take(120) + " " + trace.lines().firstOrNull { "at content." in it || "at platform." in it }.orEmpty().trim() }
        return Click(said(p), threw, p.location)
    }

    /** A tile beside or near [n] from which a walk reaches it. */
    private fun beside(n: Node, size: Pair<Int, Int>): Location? {
        val l = n.location
        val tiles = (-2..size.first + 1).flatMap { dx -> (-2..size.second + 1).map { dy -> l.transform(dx, dy, 0) } }
            .filter { RegionManager.isTeleportPermitted(it) }.sortedBy { it.getDistance(l.transform(size.first / 2, size.second / 2, 0)) }
        return tiles.firstOrNull { t -> Pathfinder.find(t, n).let { it.isSuccessful && !it.isMoveNear } }
    }

    private val climbs = Regex("climb.*|enter|exit|leave|go-.*|descend|ascend|walk-(up|down)|use|crawl.*|squeeze.*", RegexOption.IGNORE_CASE)

    /** How many tiles can be walked to from [l], counted up to 12. */
    private fun room(l: Location): Int {
        val seen = hashSetOf(l); val queue = ArrayDeque(listOf(l))
        while (queue.isNotEmpty() && seen.size < 12) {
            val at = queue.removeFirst()
            for (d in 0..3) { val dir = Direction.get(d); val to = at.transform(dir.stepX, dir.stepY, 0); if (to !in seen && dir.canMove(to)) { seen += to; queue += to } }
        }
        return seen.size
    }

    /** Climbs and caves by whose far end a player can walk on. */
    @Test fun nobody_is_set_down_where_he_cannot_walk() {
        val p = player()
        for ((id, at, option) in listOf(Triple(19791, Location(3419, 9560, 0), 0), Triple(19763, Location(2707, 10210, 0), 0), Triple(19846, Location(2741, 3830, 1), 0),
            Triple(60458, Location(2907, 3932, 0), 0), Triple(60459, Location(2920, 3932, 0), 0), Triple(17961, Location(3605, 3161, 1), 0), Triple(1747, Location(2597, 3107, 0), 0), Triple(4774, Location(2729, 2766, 0), 0))) {
            val s = RegionManager.getObject(at.x, at.y, at.z, id)!!
            val from = if (id == 19846) Location(2744, 3830, 1) else beside(s, s.definition.sizeX to s.definition.sizeY)!!
            val c = click(p, from, s, option); TestUtils.advanceTicks(8, false)
            assertTrue(p.location != from && (room(p.location) >= 12 || id == 19763 /* the ledge between the cave and the handholds */ && room(p.location) >= 3), "${s.name} $id to ${p.location}: ${room(p.location)} tiles ${c.said}")
        }
        p.close()
    }

    @Test fun every_loc_on_the_map_answers() {
        val dead = ArrayList<Pair<Int, String>>(); val threw = ArrayList<Pair<Int, String>>(); val lands = ArrayList<Pair<Int, String>>(); val noWay = ArrayList<Pair<Int, String>>(); val noBack = ArrayList<Pair<Int, String>>()
        val full = Sweep.full > 0
        // each loc's nearest place to a busy spot: one click on each of its options there, and on every climb
        val nearest = HashMap<Int, Location>(); val climbing = ArrayList<Pair<Int, Location>>()
        for (s in MapSquares.all()) {
            if (!s.clean || !full && ((s.rx shl 6) to (s.ry shl 6)) !in listOf(3200 to 3200, 3200 to 3392)) continue
            for (k in s.objects.indices step 4) {
                val id = s.objects[k]; val def = SceneryDefinition.forId(id)
                val l = Location.create(s.objects[k + 1], s.objects[k + 2], s.objects[k + 3])
                val options = Sweep.options(def.options)
                if (options.isEmpty() && def.childrenIds == null) continue
                if (nearest[id]?.let { far(l) < far(it) } != false) nearest[id] = l
                if (options.any { it.startsWith("climb", true) }) climbing += id to l
            }
        }
        val all = (nearest.map { it.key to it.value } + climbing).distinct().sortedBy { far(it.second) }.let { if (full) it else it.filter { (id, _) -> id !in silent }.take(70) }
        var p = player(); var clicks = 0; val began = System.currentTimeMillis()
        for ((id, l) in all) {
            val s = try { RegionManager.getObject(l.x, l.y, l.z, id) } catch (e: Throwable) { null } ?: continue
            val shown = s.getChild(p)
            val turned = s.rotation and 1 == 1
            val size = if (turned) s.definition.sizeY to s.definition.sizeX else s.definition.sizeX to s.definition.sizeY
            val options = shown.definition.options ?: continue
            if (Sweep.options(options).isEmpty()) continue
            val name = "${shown.name} ${shown.id}${if (shown.id != id) " (of $id)" else ""} at ${l.x},${l.y},${l.z}"
            val from = beside(s, size)
            if (from == null) { noWay += far(l) to "$name ${Sweep.options(options)}"; continue }
            for ((i, o) in options.withIndex()) {
                if (o == null || o == "null" || o.equals("examine", true) || o.equals("hidden", true) || o.equals("collect", true) || o == "Exchange" || o == "History") continue // the exchange's box needs its database
                if (RegionManager.getObject(l.x, l.y, l.z, id) == null) break // an earlier option took it away
                val c = click(p, from, s, i)
                if (++clicks % 250 == 0) { p.close(); p = player() }
                if (clicks % 1000 == 0) println("SWEEP $clicks clicks, ${(System.currentTimeMillis() - began) / clicks} ms each")
                if (c.said.any { "Nothing interesting" in it }) dead += far(l) to "$o on $name"
                c.threw?.let { threw += far(l) to "$o on $name: $it" }
                val went = c.at.z != from.z || c.at.getDistance(from) > 6
                if (!went) continue
                if (!RegionManager.isTeleportPermitted(c.at) && room(c.at) < 12) lands += far(l) to "$o on $name lands on ${c.at.x},${c.at.y},${c.at.z}, ${room(c.at)} tiles"
                else if (o.startsWith("climb", true)) {
                    val back = (-4..4).flatMap { dx -> (-4..4).mapNotNull { dy -> RegionManager.getObject(c.at.transform(dx, dy, 0)) } }
                        .filter { b -> Sweep.options(b.getChild(p).definition.options).any { climbs.matches(it) } }.sortedBy { it.location.getDistance(c.at) }
                    if (back.isEmpty()) noBack += far(l) to "$o on $name to ${c.at.x},${c.at.y},${c.at.z}: nothing there to leave by"
                }
            }
        }
        p.close()
        fun text(title: String, l: List<Pair<Int, String>>) = "== $title: ${l.size}\n" + l.sortedBy { it.first }.joinToString("\n") { "${it.first} ${it.second}" } + "\n"
        val out = text("answers nothing", dead) + text("throws", threw) + text("lands where nobody can stand", lands) + text("no way back", noBack) + text("no tile to click it from", noWay)
        java.io.File("target/world-locs.txt").writeText("$clicks clicks on ${all.size} locs\n$out")
        if (!full) assertTrue(dead.isEmpty() && threw.isEmpty() && lands.isEmpty()) { out.take(6000) }
    }

    @Test fun every_npc_that_stands_somewhere_answers() {
        val dead = ArrayList<Pair<Int, String>>(); val threw = ArrayList<Pair<Int, String>>()
        val full = Sweep.full > 0
        val spawns = NPCSpawner.spawns().groupBy { it.id }.map { (_, l) -> l.minByOrNull { far(it.location) }!! }.filter { full || far(it.location) <= 12 }.sortedBy { far(it.location) }
        var p = player(); var clicks = 0
        for (s in spawns) {
            val n = NPC.create(s.id, s.location).also { it.isWalks = false; it.isNeverWalks = true; it.init() }
            val shown = n.getShownNPC(p)
            val options = shown.definition.options
            val from = beside(n, n.size() to n.size())
            if (options != null && from != null) for ((i, o) in options.withIndex()) {
                if (o == null || o == "null" || o.equals("attack", true) || o.equals("examine", true) || o.equals("hidden", true) || o.equals("collect", true) || o.startsWith("info-", true)) continue
                val c = click(p, from, n, i)
                if (++clicks % 250 == 0) { p.close(); p = player() }
                val name = "${shown.name} ${shown.id} at ${s.location.x},${s.location.y},${s.location.z}"
                if (c.said.any { "Nothing interesting" in it }) dead += far(s.location) to "$o on $name"
                c.threw?.let { threw += far(s.location) to "$o on $name: $it" }
            }
            n.isRespawn = false; n.clear()
        }
        p.close()
        val out = "$clicks clicks on ${spawns.size} npcs\n== answers nothing: ${dead.size}\n" + dead.sortedBy { it.first }.joinToString("\n") { "${it.first} ${it.second}" } +
            "\n== throws: ${threw.size}\n" + threw.sortedBy { it.first }.joinToString("\n") { "${it.first} ${it.second}" }
        java.io.File("target/world-npcs.txt").writeText(out)
        if (!full) assertTrue(dead.isEmpty() && threw.isEmpty()) { out.take(6000) }
    }

    /** Someone to buy from: each shop's keeper, or a shape of one, stands in the world. */
    @Test fun every_shopkeeper_stands_somewhere() {
        val here = NPCSpawner.spawns().flatMapTo(HashSet()) { s -> listOf(s.id) + core.cache.def.impl.NPCDefinition.forId(s.id).childNPCIds?.toList().orEmpty() }
        val gone = core.game.shops.Shops.shopsByNpc.entries.groupBy({ it.value }, { it.key }).filter { (_, keepers) -> keepers.none { it in here } }.map { (shop, keepers) -> "${shop.title} $keepers" }
        assertEquals(emptyList<String>(), gone.sorted())
    }

    /** Each glider's pilot stands by it, so that the map he opens shows where you are. */
    @Test fun every_glider_has_its_own_pilot() {
        for (g in content.travel.Gliders.values()) if (g.npc in setOf(3809, 3810, 3811, 3812))
            assertTrue(NPCSpawner.spawns().any { it.id == g.npc && it.location.getDistance(g.location) < 8 }, "$g")
    }

    /** Somebody near [s] clicks its npc and gets to him. What he stands on says nothing of it: the top of Marim's wall and a
     *  ship's deck are objects with no floor of their own, a counter has him behind it, and a throne has her own place to stand before it. */
    private fun answers(s: NPCSpawner.Spawn): Boolean {
        val options = core.cache.def.impl.NPCDefinition.forId(s.id).options ?: return true
        val i = options.indexOfFirst { it != null && (it.equals("talk-to", true) || it.equals("attack", true)) }.takeIf { it >= 0 } ?: options.indexOfFirst { it != null && it != "null" && !it.equals("examine", true) }
        if (i < 0) return true
        RegionManager.forId(s.location.regionId).flagActive()
        val n = NPC.create(s.id, s.location); n.isWalks = false; n.isNeverWalks = true; n.init(); n.isAggressive = false
        val from = (-12..13).flatMap { dx -> (-12..13).map { dy -> s.location.transform(dx, dy, 0) } }.filter { it.getDistance(s.location) >= 2 && (0..3).any { d -> Direction.get(d).canMove(it) } && (RegionManager.isLandscape(it) || RegionManager.getObject(it) != null || it.z > 0 && RegionManager.getObject(it.transform(0, 0, -1)) != null) }
            .sortedBy { (if (RegionManager.isTeleportPermitted(it)) 0 else 20) + it.getDistance(s.location) }.take(40).filterIndexed { k, _ -> k % 8 == 0 }
        val p = player()
        val got = from.any { t ->
            p.interfaceManager.closeChatbox(); p.dialogueInterpreter.close(); p.pulseManager.clear(); p.scripts.reset(); p.unlock(); p.walkingQueue.reset(); p.properties.teleportLocation = null
            p.location = t; TestUtils.advanceTicks(1, false); said(p)
            PacketProcessor.enqueue(Packet.NpcAction(p, i, n.clientIndex))
            var told = ""; var ok = false
            for (k in 0 until 20) { TestUtils.advanceTicks(1, false); p.skills.lifepoints = 99; told += said(p); ok = if (options[i].equals("attack", true)) n.getAttribute<Any?>("combat-attacker", null) === p else p.dialogueInterpreter.dialogue != null || p.interfaceManager.hasChatbox(); if (ok || "reach that" in told) break }
            ok || !options[i].equals("attack", true) && !options[i].equals("talk-to", true) && "reach that" !in told
        }
        n.isRespawn = false; n.clear(); p.close()
        return got
    }

    /** Whom a player can talk to or fight can be got to: `-Dsweep` lists those who can't; the gate, some who stand in odd places. */
    @Test fun every_npc_can_be_got_to() {
        val broken = Broken("world-spawns")
        val odd = setOf(1441, 3467, 12981) // on a wall, by the water, on a throne
        for (s in NPCSpawner.spawns()) if (if (Sweep.full == 0) s.id in odd else Sweep.options(core.cache.def.impl.NPCDefinition.forId(s.id).options).isNotEmpty())
            broken.check(Sweep.full > 0 && beside(NPC.create(s.id, s.location), 1 to 1) != null || answers(s), "cannot be got to") { "${core.cache.def.impl.NPCDefinition.forId(s.id).name} (${s.id}) at ${s.location.x},${s.location.y},${s.location.z}" }
        broken.write()
        if (Sweep.full == 0) assertTrue(broken.empty) { broken.toString() }
    }

    /** Where a spell, a jewel or a tablet puts the player, he can stand; `-Dsweep`, everywhere the code teleports to. */
    @Test fun every_teleport_lands_where_one_can_stand() {
        val broken = Broken("world-teleports")
        val tile = Regex("""Location(?:\.create)?\(\s*(\d{4}),\s*(\d{4,5}),\s*([0-3])\s*\)""")
        val travel = Regex("skill/magic/|EnchantedJewellery|TeleTabs")
        for (f in java.io.File("src/main/content").walk()) if (f.extension in setOf("kt", "java") && (Sweep.full > 0 || travel.containsMatchIn(f.path))) f.readLines().forEachIndexed { n, line ->
            if (travel.containsMatchIn(f.path) || "tele" in line.lowercase()) for (m in tile.findAll(line)) {
                val l = m.destructured.let { (x, y, z) -> Location.create(x.toInt(), y.toInt(), z.toInt()) }
                broken.check(RegionManager.isTeleportPermitted(l), "blocked") { "${f.name}:${n + 1} $l, ${room(l)} tiles" }
            }
        }
        broken.write()
        if (Sweep.full == 0) assertTrue(broken.empty) { broken.toString() }
    }

    /** The 2009 wiki's pages say these drop nothing, or what they drop is their quest's or minigame's to give. */
    private val dropless = setOf("Duck", "Shadow spider", "Ghost", "Scorpion", "Poison Scorpion", "Pit Scorpion", "Poison spider", "King Scorpion", "Khazard Ogre", "Elvarg", "Wormbrain",
        "San Tojalon", "Irvig Senay", "Ranalph Devere", "Death wing", "Dad", "Plague frog", "Crypt spider", "Giant crypt spider", "Spinolyp", "Angry unicorn", "Angry goblin", "Angry bear",
        "Fear reaper", "Confusion beast", "Hopeless creature", "Giant mosquito", "Tanglefoot", "Baby tanglefoot", "Vampyre juvenile", "Vampyre juvinate", "Blessed spider", "Mudskipper",
        "Ghostly warrior", "Giant lobster", "Grave scorpion", "Security Guard", "Magic dummy", "Melee dummy", "null", "Chinchompa", "Carnivorous chinchompa", "Gull", "Lucien", "Ungadulu", "Tarik", "Golem guard")
    /** No page of 2009 says what these drop. */
    private val unsourced = setOf("Gnome", "Gnome woman", "Penguin", "Khazard Scorpion", "Shade", "Foreman", "Mercenary Captain", "Jungle savage", "Twig", "Bedabin Nomad Fighter", "Freygerd", "Lensa",
        "Jennella", "Warrior", "Shadow", "Lost barbarian", "Temple guardian", "Blessed giant rat", "Souless", "Giant crab", "Bardur", "Bandit looter", "Small scarab")
    /** Bodies whose own swing or fall is not known, and those whose script plays it. */
    private val still = setOf("Duck", "Ugthanki", "Twig", "Berry", "Grizzly bear cub", "Loar Shadow", "Phrin Shadow", "Riyl Shadow", "Asyn Shadow", "Fiyr Shadow", "null", "Killerwatt",
        "Tanglefoot", "Baby tanglefoot", "Chinchompa", "Carnivorous chinchompa", "Zamorak mage", "Shady stranger", "Suspicious outsider", "Golem guard", "Small scarab")

    /** Everything that can be fought: life points, a way to strike, a hit within its level's reach, something dropped, and back again after. */
    @Test fun every_monster_that_stands_somewhere_can_fight() {
        val broken = Broken("world-monsters")
        val p = player()
        for ((id, at) in NPCSpawner.spawns().groupBy { it.id }) {
            val n = NPC.create(id, at[0].location); val def = n.definition
            if (!def.hasAttackOption()) continue
            n.initConfig()
            val level = def.combatLevel; val name = "${def.name} ($id) level $level"; val where = { "$name at ${at[0].location.x},${at[0].location.y},${at[0].location.z} x${at.size}" }
            broken.check(level == 0 || def.name == "null" || n.skills.maximumLifepoints > 0, "no life points", where)
            broken.check(def.name in still || (0..2).any { (def.getCombatAnimation(it)?.id ?: 0) > 0 }, "no attack animation", where)
            broken.check(def.name in still || (def.getCombatAnimation(4)?.id ?: 0) > 0, "no death animation", where)
            val t = def.dropTables
            broken.check(def.name in dropless || def.name in unsourced || t != null && (t.table.isNotEmpty() || t.table.guaranteedItems.isNotEmpty()), "drops nothing", where)
            val hit = core.game.node.entity.combat.CombatStyle.MELEE.swingHandler.calculateHit(n, p, 1.0)
            broken.check(hit <= 8 + level * 0.4, "hits far over its level", { where() + " max $hit" })
            broken.check(level < 20 || hit > 0, "never hits", where)
            broken.check(level == 0 || def.name == "null" || n.skills.maximumLifepoints in level / 6..level * 6 + 20, "life points far from its level", { where() + " ${n.skills.maximumLifepoints}" })
        }
        p.close(); broken.write()
        assertTrue(broken.empty) { broken.toString() }
    }

    /** The queue of blows [p] takes, each kept with who dealt it, the misses too. */
    private fun blows(p: Player): List<core.game.node.entity.Entity?> {
        val dealt = ArrayList<core.game.node.entity.Entity?>()
        val queue = core.game.node.entity.combat.ImpactHandler::class.java.getDeclaredField("impactQueue").apply { isAccessible = true }
        queue.set(p.impactHandler, object : java.util.LinkedList<core.game.node.entity.combat.ImpactHandler.Impact>() {
            override fun add(element: core.game.node.entity.combat.ImpactHandler.Impact): Boolean { dealt += element.source; return super.add(element) }
        })
        return dealt
    }

    private val memo = HashMap<Int, String?>()
    /** The skeleton [d] stands and walks on. */
    private fun body(d: core.cache.def.impl.NPCDefinition): String? = core.cache.def.impl.RenderAnimationDefinition.forId(d.renderAnimationId)?.let { r -> listOf(r.standAnimationId, r.walkAnimationId).filter { it >= 0 }.firstNotNullOfOrNull { tests.PortedNpcAnimationsTest.base(it, memo) } }

    /** The animations npcs of that [body] have in the config's [slot], the commonest first: what one with another's may take. */
    private fun kin(body: String, slot: Int): List<Pair<Int, Int>> = kins.getOrPut(slot) {
        val by = HashMap<String, HashMap<Int, Int>>()
        for (id in 0 until 8590) { val d = core.cache.def.impl.NPCDefinition.forId(id) ?: continue; val seq = d.getCombatAnimation(slot)?.id ?: continue; val b = tests.PortedNpcAnimationsTest.base(seq, memo) ?: continue; by.getOrPut(b) { HashMap() }.merge(seq, 1, Int::plus) }
        by
    }[body].orEmpty().entries.sortedByDescending { it.value }.take(3).map { it.key to it.value }
    private val kins = HashMap<Int, HashMap<String, HashMap<Int, Int>>>()

    /** Kinds that wait to be struck first: a killerwatt at rest changes into the one that fights. */
    private val idle = setOf(3202)

    /** Kinds whose way to fight is this config's own, or that stand beside something, kept in the gate's sample. */
    private val mended = setOf(13, 116, 163, 852, 862, 870, 2880, 3851, 5524, 6216, 7829, 8327)

    /** Set on someone with Defence 1 beside it, a kind strikes within forty ticks, be it a nought (one in twenty; `-Dsweep=1`, all),
     *  and every kind swings, flinches and falls as its own body can. */
    @Test fun every_monster_strikes() {
        val broken = Broken("world-fights"); var fought = 0; val began = System.currentTimeMillis()
        val kinds = NPCSpawner.spawns().groupBy { it.id }.filter { (id, _) -> core.cache.def.impl.NPCDefinition.forId(id).hasAttackOption() && id !in idle }.toList()
        for ((id, _) in kinds) for ((what, slot) in listOf("swings" to 0, "flinches" to 3, "falls" to 4)) {
            val d = core.cache.def.impl.NPCDefinition.forId(id); val seq = d.getCombatAnimation(slot)?.id ?: 0; val body = body(d)
            if (seq <= 0 || body == null || "dummy" in d.name) continue
            val own = tests.PortedNpcAnimationsTest.base(seq, memo)
            if (own == null || own == body) continue
            val kin = kin(body, slot) // a body none of its kind has one for moves on a second skeleton of the cache's own
            if (kin.isNotEmpty()) broken.add("$what with another body's animation", "${d.name} ($id) $seq, its own kind's $kin")
        }
        for (batch in kinds.filterIndexed { i, (id, _) -> Sweep.full > 0 || i % 20 == 0 || id in mended }.chunked(700)) {
            class Fight(val n: NPC, val at: Location, val p: MockPlayer, val dealt: List<core.game.node.entity.Entity?>) {
                val struck get() = (dealt + p.getAttribute<Any?>("combat-attacker", null)).any { (it as? NPC)?.id == n.id } // the one that stands there already counts, and a spell that splashes
            }
            val fights = ArrayList<Fight>()
            for ((id, at) in batch) {
                val name = "${core.cache.def.impl.NPCDefinition.forId(id).name} ($id)"
                var n: NPC? = null; var by: Location? = null
                for (s in at.take(12)) {
                    val one = NPC.create(id, s.location); val size = one.size()
                    by = listOf(-1 to 0, size to 0, 0 to -1, 0 to size).map { (x, y) -> s.location.transform(x, y, 0) }.firstOrNull { t ->
                        val into = Direction.getDirection(t, s.location.transform((t.x - s.location.x).coerceIn(0, size - 1), (t.y - s.location.y).coerceIn(0, size - 1), 0))
                        RegionManager.isTeleportPermitted(t) && RegionManager.isTeleportPermitted(s.location) && into.canMove(t.transform(into)) }
                    if (by != null) { n = one; break }
                }
                if (n == null || by == null) { println("SWEEP no room beside $name"); broken.check(id !in mended, "cannot be struck") { "$name: in something's way" }; continue }
                n.isWalks = false; n.init(); n.isAggressive = false
                val p = player(); p.skills.setStaticLevel(Skills.DEFENCE, 1); p.skills.setLevel(Skills.DEFENCE, 1); p.setAttribute("tutorial:complete", true); p.location = by
                if (p.properties.isRetaliating) p.settings.toggleRetaliating() // he stands still
                if (id in mended) broken.check(core.game.node.entity.combat.CombatStyle.MELEE.swingHandler.canSwing(p, n) == core.game.node.entity.combat.InteractionType.STILL_INTERACT, "cannot be struck") { name }
                fights += Fight(n, n.location, p, blows(p))
            }
            TestUtils.advanceTicks(1, false)
            for (t in 0 until 40) {
                val going = fights.filter { f -> !f.struck }
                if (going.isEmpty()) break
                for (f in going) { RegionManager.forId(f.n.location.regionId).flagActive() /* the last batch's players left it to sleep */; f.p.skills.lifepoints = 99
                    f.n.properties.isMultiZone = true; f.p.properties.isMultiZone = true // whoever else stands there takes no turn of his
                    if (t % 5 == 0 && f.n.properties.combatPulse.getVictim() !== f.p) { f.n.properties.teleportLocation = f.at; f.n.attack(f.p) /* its other foes led it off */ } }
                TestUtils.advanceTicks(1, false)
            }
            for (f in fights) {
                val d = f.n.definition; val name = "${d.name} (${f.n.id}) level ${d.combatLevel} ${f.n.javaClass.simpleName} at ${f.n.location}"; fought++
                if (!f.struck) broken.add("never strikes", "$name, ${runCatching { f.n.getSwingHandler(false).let { "${it.type} ${it.canSwing(f.n, f.p)}" } }.getOrNull()}, he at ${f.p.location}, fought by ${f.p.getAttribute<Any?>("combat-attacker", null)}")
                f.n.isRespawn = false; f.n.clear(); f.p.close()
            }
            TestUtils.advanceTicks(2, false)
        }
        println("SWEEP $fought fights in ${System.currentTimeMillis() - began} ms")
        broken.write()
        assertTrue(broken.empty) { broken.toString() }
    }
}

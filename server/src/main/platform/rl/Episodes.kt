package platform.rl

import content.data.Quests
import core.ServerConstants
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.system.config.GroundSpawnLoader
import core.game.system.config.NPCSpawner
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import platform.agent.QuestHelper
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.FileReader
import kotlin.math.abs
import kotlin.math.max

/**
 * Episodes: the tasks an environment can start, how a fresh episode is made without restarting
 * the world, and what each step pays.
 *
 * A task is a fixture (where the player starts and with what), the area of the world it touches, a tick budget, a
 * success test and a reward over the step's events. Reset is soft and per task: the character starts over (its save is
 * removed and it logs in new), and the task's area is put back as the world loaded it (its spawned NPCs made again,
 * its ground items cleared and its item spawns laid again, every scenery change still waiting to be undone undone),
 * with the game clock, the tick counter and the generators set from the episode's seed. That is sound for a task when
 * two episodes from one seed end alike (ResetTest): state outside the area, or in the hundreds of singletons a task
 * does not touch, is not reset.
 */
object Episodes {
    /** What one step changed, read from the agent's events. */
    class Delta(val xp: DoubleArray, val dealt: Int, val taken: Int, val kills: List<String>, val died: Boolean)

    class Task(
        val name: String, val description: String,
        /** The tile the observation's coordinates count from, and the middle of the area a reset puts back. */
        val anchor: Location, val area: Int, val budget: Int,
        val fixture: Map<String, Any?>,
        val quest: Quests? = null,
        val success: (Player, Episode) -> Boolean,
        val failure: (Delta) -> Boolean = { it.died },
        val reward: (Delta, Episode, Boolean) -> Double,
        /** A duel's build ([Duel]): the task then has the duel's own space, and its players fight in pairs. */
        val build: Duel.Build? = null,
        /** duel_mixed: each side's build is drawn per episode (Duel.draw); [build] is then only the task's nominal kit. */
        val mixed: Boolean = false,
        /** duel_macro: the macro space (DuelMacro), its pair's starts drawn within [DuelMacro.SPREAD] tiles of the anchor. */
        val macro: Boolean = false,
        /** A space of its own (boss_graardor's "boss", the generals' "boss_gwd": Boss), over what the fields above make it. */
        val spaceName: String? = null,
    ) {
        /** The contract's space its steps use: "click" (Space), "duel" (Duel), "duel_macro" (DuelMacro) or "boss" (Boss). */
        val space get() = spaceName ?: if (macro) "duel_macro" else if (build != null) "duel" else "click"
    }

    /** One player's episode: the task, its seed, how far it has run, and the tables its last observation listed. */
    class Episode(val player: String, val task: Task, val seed: Long, val gamma: Double, val guide: JSONObject?, val params: Map<String, Any?> = emptyMap()) {
        var steps = 0
        var ticks = 0
        var seen = 0L
        var done = false
        var returned = 0.0
        var potential = 0.0
        var tables = Space.Tables()
        var carried = 0
        /** A duel's side of the fight (Duel.begin). */
        var side: Duel.Side? = null
        /** The build this episode's side fights in: the task's, or in duel_mixed its draw. */
        var build: Duel.Build? = task.build
        /** The arena's champion: waits in the Duel Arena's lobby (no side) until a player challenges it (Env.challenged). */
        var champion = false
        /** A side of a real friendly duel at the Duel Arena (env_reset's `duel_arena`: the arena's matches): on a real-time
         *  world its pair's batched steps are paced (Env.pacedPairs). */
        var duelArena = false
        /** A scripted duellist (env_reset's `scripted`): what it was asked for, kept over its restarts, and this episode's draw. */
        var scripted: Scripted.Spec? = null
        var fighter: Scripted.Fighter? = null
        /** Forced engagement (env_reset's `engage`): its fights' sides are begun with it (Duel.Side.engage), kept over restarts. */
        var engage = false
        /** duel_macro's venge head open (env_reset's `venge`): its fights' sides are begun with it (Duel.Side.venge), kept over restarts. */
        var venge = false
        /** duel_macro's tank option and stack options open (env_reset `tank`, `stack`), kept over restarts. */
        var tank = false; var stack = false
        /** duel_macro's arms open (env_reset `arms`: melee 7-29, mage 3-15, attack 5), kept over restarts. */
        var arms = false
        /** duel_macro's click budget (env_reset's `clicks`), drawn for each fight's side (Duel.Side.clicks); kept over restarts. */
        var clicks: DuelMacro.Budget? = null
        /** a duel set's attack speed (env_reset attack_speed), 0 for the world's dial; kept over restarts */
        var attackSpeed = 0.0
        /** a cave or Inferno set's bolt effects (env_reset bolt_effects), 0 for the world's dial; kept over restarts */
        var boltEffects = 0.0
        /** a duel or boss set's rune saving (env_reset rune_saving), 0 for the world's dial; kept over restarts */
        var runeSaving = 0.0
        /** A champion's or a Duel Arena pair's paced steps on a real-time world (Env.paced, Env.pacedPairs): the tick of the
         *  last, and what its click did. */
        var pacedAt = 0
        var pacedDid = "nothing yet"
        /** A mixed-build task's side fixed to one kit (env_reset's `kit`, Duel.kit): its build, kept over restarts, never drawn. */
        var kit: Duel.Build? = null
        /** Where its fixture stands and its fight zone's middle: the task's anchor, or its pair's copy of the play area. */
        var anchor: Location = task.anchor
        /** A boss task's fight (Boss.begin). */
        var fight: Boss.Fight? = null
        /** A team fight's seat that goes on from the fight its team won (env_reset's carry): that fight. */
        var wonFight: Boss.Fight? = null
        /** The players of a boss task's room (env_reset's room), in the set's order; empty for one alone or a person's seat. */
        var room: List<String> = emptyList()
        /** The general a boss task's episode fights (Boss.draw: boss_gwd draws one of the four). */
        var general: Boss.General? = null
        /** A boss set's room (env_reset's room: its player's index / room): the team a staged fight's instance belongs to. */
        var team = 0
        /** A seat (env_seat): a player of the world fighting a boss in their own kit ([bossKit]: Boss.own), stepped paced
         *  on a real-time world; nothing of theirs is reset or cleared, and the episode ends with the fight. */
        var seat = false
        var bossKit: Boss.Kit? = null
    }

    private val woodcutting = Task("woodcutting", "Woodcutting from 1 to `level` (default 10) with a bronze axe among the trees west of Lumbridge castle (30s in the combat skills); pays the step's Woodcutting xp / 100.",
        Location(3160, 3225, 0), 40, 6000,
        // combat 30s: the area's goblins and rats leave a player of that level alone, so the task is the trees
        mapOf("stats" to mapOf("Woodcutting" to 1, "Attack" to 30, "Strength" to 30, "Defence" to 30, "Hitpoints" to 30), "hitpoints" to 30, "inventory" to listOf(mapOf("item" to "Bronze axe")), "bank" to emptyList<Any>(), "equipment" to emptyList<Any>()),
        success = { p, e -> p.skills.getStaticLevel(Skills.WOODCUTTING) >= ((e.params["level"] as? Number)?.toInt() ?: 10) },
        reward = { d, _, _ -> d.xp[Skills.WOODCUTTING] / 100.0 })

    private val cow = Task("cow", "Kill a cow in the field east of Lumbridge with a bronze sword and 10s in the melee skills; pays damage dealt / 8 less damage taken / 10, +1 for the kill, -1 for dying.",
        Location(3257, 3270, 0), 24, 500,
        mapOf("stats" to mapOf("Attack" to 10, "Strength" to 10, "Defence" to 10, "Hitpoints" to 10), "inventory" to emptyList<Any>(), "bank" to emptyList<Any>(),
            "equipment" to listOf(mapOf("item" to "Bronze sword"))),
        success = { _, _ -> false }, // the kill event ends it (reward and [ended])
        reward = { d, _, _ -> d.dealt / 8.0 - d.taken / 10.0 + (if (d.kills.any { it == "Cow" }) 1.0 else 0.0) - (if (d.died) 1.0 else 0.0) })

    private val cooks = Task("cooks_assistant", "Cook's Assistant from the start in the Lumbridge castle kitchen with nothing in hand; +1 when it is done. With a guide given at reset, also the potential-based shaping gamma * phi(s') - phi(s), phi the guide step's place in its order (never in the observation).",
        Location(3209, 3214, 0), 64, 20000,
        mapOf("stats" to emptyMap<String, Any>(), "inventory" to emptyList<Any>(), "bank" to emptyList<Any>(), "equipment" to emptyList<Any>(), "quests" to mapOf("Cook's Assistant" to 0)),
        quest = Quests.COOKS_ASSISTANT,
        success = { p, _ -> p.questRepository.getStage(Quests.COOKS_ASSISTANT) >= 100 },
        reward = { _, _, won -> if (won) 1.0 else 0.0 })

    private val duelPure = Task("duel_pure", "A 1v1 fight between two 1-defence melee pures (75 Attack, 99 Strength, 90 Hitpoints, 52 Prayer; whip and a dragon dagger, sharks, karambwans, super attack and strength, two prayer potions) side by side in a fight zone east of the Duel Arena; players pair in order (0-1, 2-3, ...). Pays the survivor 1 + 0.3 x its share of hitpoints left, the one who died -1, a double death or the budget 0.",
        Duel.ANCHOR, 16, 1000, emptyMap(),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, build = Duel.PURE)

    private val duelTribrid = Task("duel_tribrid", "A 1v1 fight between two 1-defence tribrids on the Ancient spellbook (75 Attack, 99 Strength, 90 Hitpoints, 52 Prayer, 99 Ranged, 94 Magic; ancient staff and robes to start, switches to whip, dragon dagger and rune crossbow with diamond bolts (e); runes for 20 ice and 10 blood barrages; sharks, karambwans, super attack and strength, ranging, two prayer potions) side by side in a fight zone east of the Duel Arena; players pair in order (0-1, 2-3, ...). Pays the survivor 1 + 0.3 x its share of hitpoints left, the one who died -1, a double death or the budget 0.",
        Duel.ANCHOR, 16, 1000, emptyMap(),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, build = Duel.TRIBRID)

    private val duelNh = Task("duel_nh", "A 1v1 fight between two 1-defence NH tribrids on the Ancient spellbook (75 Attack, 99 Strength, 90 Hitpoints, 52 Prayer, 99 Ranged, 94 Magic; ancient staff and robes to start; whip, granite maul, Armadyl godsword, dragon claws and rune crossbow with diamond bolts (e) to switch to, with black d'hide chaps, an amulet of strength and an obsidian cape, each item by its own click; runes for 20 ice and 10 blood barrages; sharks, karambwans, super attack and strength, ranging, two Saradomin brews and a super restore; Eagle Eye and Mystic Might beside the melee boosts) side by side in a fight zone east of the Duel Arena; players pair in order (0-1, 2-3, ...). Pays the survivor 1 + 0.3 x its share of hitpoints left, the one who died -1, a double death or the budget 0.",
        Duel.ANCHOR, 16, 1000, emptyMap(),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, build = Duel.NH)

    private val duelMain = Task("duel_main", "A 1v1 fight between two 2009 mains on the Ancient spellbook (99 Attack, Strength, Defence, Hitpoints, Ranged, Magic and Prayer; helm of neitiznot, amulet of fury, fire cape, Barrows gloves, dragon boots and berserker ring throughout; ancient staff, Infinity and mage's book to start; whip, Armadyl godsword and rune crossbow with diamond bolts (e) to switch to, with Bandos chestplate and tassets, black d'hide body and chaps and a dragonfire shield, each item by its own click; runes for 20 ice and 10 blood barrages; sharks, karambwans, super attack and strength, ranging, two Saradomin brews and a super restore; Piety, Eagle Eye and Mystic Might) side by side in a fight zone east of the Duel Arena; players pair in order (0-1, 2-3, ...). Pays the survivor 1 + 0.3 x its share of hitpoints left, the one who died -1, a double death or the budget 0.",
        Duel.ANCHOR, 16, 1000, emptyMap(),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, build = Duel.MAIN)

    private val duelMixed = Task("duel_mixed", "A 1v1 fight in which each side's build is drawn each episode, each side on its own: the pure, the tribrid, the NH tribrid or the main (99 in every combat stat and Prayer; Infinity, Bandos and black d'hide switches with a dragonfire shield, whip, Armadyl godsword and rune crossbow, Ancient Magicks, Piety), its combat stats moved by up to 10 either way within what its kit, its prayers and its spells ask (a build with runes keeps the 94 Magic ice barrage asks) and 99, a quarter of the time its kit a tier down (whip to dragon scimitar, Bandos to dragon, Infinity to mystic, ...), and up to 3 of its food and 1 of its combo food fewer. All styles, every build's steps and Smite open; a step or walk stops at the fight zone's edge, 12 tiles either way from the first of the pair's start. The kit below is the main's; each side's observation says what it and its opponent are. Side by side in a fight zone east of the Duel Arena; players pair in order (0-1, 2-3, ...). Pays the survivor 1 + 0.3 x its share of hitpoints left, the one who died -1, a double death or the budget 0.",
        Duel.ANCHOR, 16, 1000, emptyMap(),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, build = Duel.MAIN, mixed = true)

    private val duelMacro = Task("duel_macro", "duel_nh's fight (the 1-defence NH tribrid on both sides, the same kit and stats) in the macro space after Naton1's PvP agents: one choice attacks with a style, putting on that style's whole set and its offensive prayer and attacking in the same tick (magic: ice or blood barrage; ranged; melee: the whip or a special with the godsword, the claws or the maul), beside a potion, food, karambwan, a move (next to, under, a farcast tile at a chosen distance, diagonal) and the overhead prayer, which is always chosen. Some heads depend on earlier ones (see the space's dependencies). Each side starts on its own tile within 5 of the fight zone's middle, drawn per episode; a move stops at the zone's edge. Side by side in a fight zone east of the Duel Arena; players pair in order (0-1, 2-3, ...). Pays the survivor 1 + 0.3 x its share of hitpoints left, the one who died -1, a double death or the budget 0.",
        Duel.ANCHOR, 16, 1000, emptyMap(),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, build = Duel.NH, macro = true)

    /** One macro policy for every build. */
    private val duelMacroMixed = Task("duel_macro_mixed", "duel_mixed's draw in duel_macro's space: each side's build is drawn each episode, each side on its own, from the pure, the tribrid, the NH tribrid and the main, its combat stats moved by up to 10 either way within what its kit, prayers and spells ask, a quarter of the time its kit a tier down, up to 3 of its food and 1 of its karambwans fewer. One choice attacks with a style, putting on the build's set for it and its offensive prayer and attacking in the same tick; a style, spell or special the kit does not carry is closed (a pure has no magic or range; the specials are the weapons carried). The kit below names each build's sets; the observation's kit entry says which build each side is. All styles, every build's moves and Smite open; each side starts within 5 of the fight zone's middle, drawn per episode, and a move stops at the zone's edge. Players pair in order (0-1, 2-3, ...). Pays the survivor 1 + 0.3 x its share of hitpoints left, the one who died -1, a double death or the budget 0.",
        Duel.ANCHOR, 16, 1000, emptyMap(),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, build = Duel.MAIN, mixed = true, macro = true)

    /** duel_macro_mixed with a tile step at any tick (DuelMacro.STEP_SPACE). */
    private val duelStepMixed = Task("duel_step_mixed", "duel_macro_mixed's fight in the duel_step space: duel_macro's heads and a step head after them, a walk of one or two tiles in one of eight directions taken from the line to the opponent, open at any tick this player is not frozen (its attack due or not: the step breaks the attack off, as a click on a tile does). The builds, kits, starts, zone and pay are duel_macro_mixed's.",
        Duel.ANCHOR, 16, 1000, emptyMap(),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, build = Duel.MAIN, mixed = true, macro = true, spaceName = DuelMacro.STEP_SPACE)

    val tasks: Map<String, Task> = (listOf(woodcutting, cow, cooks, duelPure, duelTribrid, duelNh, duelMain, duelMixed, duelMacro, duelMacroMixed, duelStepMixed, Boss.task) + Boss.gwdTasks + Boss.pvmTasks + Team.tasks + Caves.tasks + InfernoRl.tasks + Fog.task + Bounty.task + Pit.task + Sc.task + Castle.task + ClanWarsRl.task + Wild.task).associateBy { it.name }

    fun task(name: String): Task = tasks[name] ?: throw platform.agent.ToolError("no task \"$name\"; tasks: ${tasks.keys.joinToString()}")

    /** Ended by the task itself: a cow's kill or the quest's end, success. */
    fun won(p: Player, e: Episode, d: Delta): Boolean = e.task.success(p, e) || (e.task === cow && d.kills.contains("Cow"))

    /** The guide's potential: the current step's place in the guide's order, 0 to 1 (1 when the quest is done). */
    @Suppress("UNCHECKED_CAST")
    fun potential(p: Player, e: Episode): Double {
        val g = e.guide ?: return 0.0
        val q = e.task.quest ?: return 0.0
        val stage = p.questRepository.getStage(q)
        if (stage >= 100) return 1.0
        val steps = g["steps"] as? List<Map<String, Any?>> ?: return 0.0
        val (i, _) = QuestHelper.current(p, steps, stage)
        if (i < 0) return 0.0
        val order = (g["order"] as? List<*>)?.map { it.toString() } ?: steps.map { it["id"].toString() }
        val at = order.indexOf(steps[i]["id"].toString())
        return if (at < 0) 0.0 else at.toDouble() / order.size
    }

    // ---- reset ----

    private val npcSpawns: List<NPCSpawner.Spawn> by lazy { NPCSpawner.spawns() }

    private val itemSpawns: List<Triple<Int, Int, Pair<Location, Int>>> by lazy { // id, count, (where, respawn)
        val out = ArrayList<Triple<Int, Int, Pair<Location, Int>>>()
        for (config in JSONParser().parse(FileReader(ServerConstants.CONFIG_PATH + "ground_spawns.json")) as JSONArray) {
            val e = config as JSONObject
            val id = e["item_id"].toString().toInt()
            for (d in e["loc_data"].toString().split("-")) {
                if (d.isEmpty()) continue
                val t = d.replace("{", "").replace("}", "").split(",").map { it.trim() }
                out.add(Triple(id, t[0].toInt(), Location(t[1].toInt(), t[2].toInt(), t[3].toInt()) to t[4].toInt()))
            }
        }
        out
    }

    /** How far past a task's area the reset reaches: the regions a player in the area wakes, whose NPCs tick and draw
     *  from the same generator as the area's. */
    private const val WAKE = 128

    private fun inArea(l: Location, at: Location, r: Int) = max(abs(l.x - at.x), abs(l.y - at.y)) <= r

    /**
     * Puts [tasks]' areas back as the world loaded them (a shared world's set: every agent's task); on the game thread, with
     * no player in the world. Every scenery change
     * waiting to be undone is undone now (a cut tree stands again: its restore pulse fires early, whatever area it is in);
     * every region goes to sleep but [held] (another set's rooms and fight zones), whose copies keep their NPCs; the area's spawned
     * NPCs are removed (dead ones included, so no respawn is left pending) and made again from npc_spawns.json; its
     * ground items go and its item spawns are laid again from ground_spawns.json. The places the reset's new character
     * stands before its fixture moves it (the new-player location, then Lumbridge: Tutorial.skip) are put back the same
     * way: NPCs there tick and draw while it stands there.
     */
    fun resetArea(tasks: List<Task>, held: Set<Int> = emptySet()) {
        val areas = tasks.distinct().map { it.anchor to it.area + WAKE } + listOf(ServerConstants.START_LOCATION to WAKE, platform.agent.Tutorial.LUMBRIDGE to WAKE)
        fun inArea(l: Location) = areas.any { (at, r) -> inArea(l, at, r) }
        for (pulse in GameWorld.Pulser.currentPulses) {
            if (!pulse.javaClass.name.startsWith("core.game.node.scenery.SceneryBuilder") || !pulse.isRunning) continue
            pulse.pulse(); pulse.stop()
        }
        // every region nobody is in goes to sleep now, not on its own timer, its map kept: its NPCs stop ticking, and wake
        // in a fixed order when a player comes
        for (region in RegionManager.regionCache.values.toList()) {
            if (!region.isActive || region.id in held || !region.sleep()) continue
            // a game's own copy of a place (a Fight Cave) is nobody's now and is not come back to: asleep it stayed loaded
            // for good with its place taken, one an episode, so it is unloaded as at its own timer's end (a play area's
            // copies are permanent: they sleep)
            if (region is core.game.world.map.build.DynamicRegion) region.flagInactive()
        }
        // nothing else ticks until a player wakes it (an NPC can stay listed after its region slept: a pet's, a follower's)
        for (npc in Repository.RENDERABLE_NPCS.toList()) if (!npc.location.region.isActive) Repository.removeRenderableNPC(npc)
        for (npc in Repository.npcs.toTypedArray()) {
            if (!npc.getAttribute("spawned:npc", false) || !(inArea(npc.properties.spawnLocation ?: npc.location) || inArea(npc.location))) continue
            npc.isRespawn = false
            npc.clear()
            Repository.npcs.remove(npc)
            Repository.removeRenderableNPC(npc)
        }
        // a lean world's spawns not made yet: the area's are made here, the rest wait for their regions
        for (list in NPCSpawner.pending.values) list.removeIf { inArea(it.location) }
        NPCSpawner.pending.values.removeIf { it.isEmpty() }
        // in a play-area world the reset makes what a full world's makes, in the same order, so it draws from the
        // generators as that reset draws and a seeded episode plays out alike in both (PlayAreaTest); only a copied area's
        // spawns are made in its copies, at their own turn in the file, and its original stands empty
        if (PlayArea.on) PlayArea.clearCopies(held)
        for (s in npcSpawns) if (PlayArea.copied(s.location)) PlayArea.respawn(s, held) else if (inArea(s.location)) s.spawn()
        for (g in GroundItemManager.getItems().toTypedArray()) {
            if (!inArea(g.location)) continue
            GroundItemManager.getItems().remove(g)
            RegionManager.getRegionChunk(g.location).remove(g)
        }
        GroundSpawnLoader.forget(::inArea) // one taken is laid again below, not a second time on its old timer
        for ((id, count, how) in itemSpawns) if (inArea(how.first) && !PlayArea.copied(how.first)) GroundSpawnLoader.GroundSpawn(how.second, core.game.node.item.Item(id, count), how.first).init()
        // the NPCs tick in this list's order and draw from one generator in turn: by index, the order is the same however
        // the area's regions woke (an NPC made into an awake region joins at once, one in a sleeping region when it wakes)
        Repository.RENDERABLE_NPCS.sortWith(compareBy { it.index })
    }


    /** What a task's episode can change, as text: the player and the task's area. Two episodes that end alike read alike. */
    fun state(p: Player, task: Task): String {
        val h = StringBuilder()
        h.append(GameWorld.ticks).append('|').append(p.location).append('|').append(p.skills.lifepoints)
        for (i in 0 until Skills.SKILL_NAME.size) h.append(',').append(p.skills.getExperience(i))
        h.append('|').append(p.inventory.toArray().joinToString { it?.let { "${it.id}x${it.amount}" } ?: "-" })
        h.append('|').append(p.equipment.toArray().joinToString { it?.id?.toString() ?: "-" })
        task.quest?.let { h.append('|').append(p.questRepository.getStage(it)) }
        val npcs = Repository.npcs.filter { inArea(it.location, task.anchor, task.area) }
            .map { "${it.id}@${it.location.x},${it.location.y},${it.location.z}:${it.skills.lifepoints}:${it.respawnTick > GameWorld.ticks}" }.sorted()
        h.append('|').append(npcs.joinToString(";"))
        val items = GroundItemManager.getItems().filter { inArea(it.location, task.anchor, task.area) }.map { "${it.id}x${it.amount}@${it.location}" }.sorted()
        h.append('|').append(items.joinToString(";"))
        return h.toString()
    }

    /** [state] as a 64-bit FNV-1a hash. */
    fun hash(s: String): Long { var h = -0x340d631b7bdddcdbL; for (c in s) { h = (h xor c.code.toLong()) * 0x100000001b3L }; return h }
}

package platform.rl

import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.net.packet.`in`.Packet
import platform.agent.Agent
import platform.agent.Tools
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max

/**
 * The environment's observation and action spaces, fixed-shape and numeric, built on the game thread
 * from the engine's own state. The contract ([contract]) names every observation entry with its shape, the columns that
 * are ids (for embedding tables), whether it is partial (what a player could see) or privileged (for a critic only), and
 * every action head with the verbs that use it. Actions are the clicks a client sends, so a policy acts through the same
 * packets a player and the agent tools do.
 *
 * Targets are pointers into the last observation's tables (the K nearest NPCs, objects and ground items, nearest first):
 * what the policy saw is what it clicks, even if a latency delay has let it move since.
 */
object Space {
    const val K = 8
    const val SLOTS = 28
    const val OPTIONS = 5
    const val RADIUS = 15
    const val OBJECT_RADIUS = 10
    const val WALK = 5

    val VERBS = listOf("noop", "walk", "npc", "object", "item", "inventory", "use_on_object", "dialogue_continue", "dialogue_choose", "run")
    private val DIRS = listOf(0 to 1, 1 to 1, 1 to 0, 1 to -1, 0 to -1, -1 to -1, -1 to 0, -1 to 1) // N, NE, E, SE, S, SW, W, NW
    val HEADS = linkedMapOf("verb" to VERBS.size, "dir" to DIRS.size, "npc" to K, "object" to K, "item" to K, "slot" to SLOTS, "option" to OPTIONS)
    private val USES = mapOf("noop" to emptyList(), "walk" to listOf("dir"), "npc" to listOf("npc", "option"), "object" to listOf("object", "option"),
        "item" to listOf("item"), "inventory" to listOf("slot", "option"), "use_on_object" to listOf("slot", "object"),
        "dialogue_continue" to emptyList(), "dialogue_choose" to listOf("option"), "run" to emptyList<String>())

    /** name, shape, id columns (in the last axis), meaning. */
    private class Entry(val name: String, val shape: List<Int>, val ids: List<Int>, val doc: String)

    private val OBS = listOf(
        Entry("self", listOf(16), emptyList(), "dx, dy from the task's anchor / 64, floor / 3, hitpoints / 99, max hitpoints / 99, prayer / 99, run energy / 100, running, moving, busy (an action's pulse), attacking, in combat, target's health fraction (0: none), combat level / 126, free inventory slots / 28, the step's ticks / 16"),
        Entry("skills", listOf(Skills.SKILLS_530, 2), emptyList(), "each skill's current and base level / 99, in the game's skill order"),
        Entry("inventory", listOf(SLOTS, 2), listOf(0), "item id (0: empty), log(1 + count)"),
        Entry("equipment", listOf(14), listOf(0), "item id worn in each equipment slot (0: none)"),
        Entry("npcs", listOf(K, 7), listOf(1), "the K nearest NPCs within 15 tiles, nearest first: present, id, dx / 15, dy / 15, health fraction, fighting this player, has an Attack option"),
        Entry("objects", listOf(K, 5), listOf(1), "the K nearest objects with options within 10 tiles: present, id, dx / 15, dy / 15, number of options / 5"),
        Entry("items", listOf(K, 5), listOf(1), "the K nearest ground items within 15 tiles: present, id, dx / 15, dy / 15, log(1 + count)"),
        Entry("ui", listOf(4), emptyList(), "a dialogue to continue, a choice's option count / 5, a main interface open, a make or input box open"),
        Entry("events", listOf(6), emptyList(), "since the last step: xp gained / 100, damage dealt / 10, damage taken / 10, kills, died, items gained (inventory count delta)"),
    )
    private val PRIVILEGED = listOf(
        Entry("privileged", listOf(4 + K * 4), emptyList(), "for a critic only, never the actor: episode ticks / budget, the task's quest stage / 100, the NPCs' exact hitpoints / 99 and max / 99 and level / 126 and whether they are respawning (K x 4 after the first four), and the game tick mod 600 / 600"),
    )

    private val MASKS = linkedMapOf(
        "verb" to listOf(VERBS.size), "dir" to listOf(DIRS.size), "npc" to listOf(K), "object" to listOf(K), "item" to listOf(K), "slot" to listOf(SLOTS),
        "npc_option" to listOf(K, OPTIONS), "object_option" to listOf(K, OPTIONS), "slot_option" to listOf(SLOTS, OPTIONS), "choice" to listOf(OPTIONS))

    /** The machine-readable contract the Python side builds its spaces from (research/rl/contract.json is a copy of it). */
    fun contract(): Map<String, Any?> = linkedMapOf(
        "version" to 1,
        "observation" to OBS.map { linkedMapOf("name" to it.name, "shape" to it.shape, "id_columns" to it.ids, "partial" to true, "doc" to it.doc) },
        "privileged" to PRIVILEGED.map { linkedMapOf("name" to it.name, "shape" to it.shape, "doc" to it.doc) },
        "actions" to linkedMapOf(
            "heads" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "n" to n) },
            "verbs" to VERBS.map { v -> linkedMapOf("name" to v, "uses" to USES[v]) },
            "doc" to "act is one integer per head, in head order; only the heads its verb uses are read. option: the target's n-th option (its non-empty options in the game's order); for dialogue_choose, the n-th choice. walk: 5 tiles in direction N, NE, E, SE, S, SW, W, NW.",
        ),
        "masks" to MASKS.map { (k, s) -> linkedMapOf("name" to k, "shape" to s) },
        "id_vocab" to linkedMapOf("item" to 15000, "npc" to 9000, "object" to 60000),
        "tasks" to Episodes.tasks.values.map { linkedMapOf("name" to it.name, "budget" to it.budget, "space" to it.space, "doc" to it.description) + (it.build?.let { b -> mapOf("kit" to if (it.macro) DuelMacro.kit(b, it.mixed) else b.kit()) } ?: if (Boss.owns(it)) mapOf("kit" to Boss.kitText(it)) else emptyMap()) },
        "spaces" to linkedMapOf("duel" to Duel.contract(), "duel_macro" to DuelMacro.contract(), DuelMacro.STEP_SPACE to DuelMacro.contract(step = true), Boss.SPACE to Boss.contract(), Boss.GWD_SPACE to Boss.GWD_LAYOUT.contract(), Boss.PVM_SPACE to Boss.PVM_LAYOUT.contract(), Boss.PVM1_SPACE to Boss.PVM1_LAYOUT.contract(), Boss.TRIP_SPACE to Boss.TRIP_LAYOUT.contract(), Boss.HOUR_SPACE to Boss.HOUR_LAYOUT.contract(), Boss.SEAT_SPACE to Boss.SEAT_LAYOUT.contract(), Boss.SEAT_HOUR_SPACE to Boss.SEAT_HOUR_LAYOUT.contract(), Team.SPACE to Team.LAYOUT.contract(), Caves.SPACE to Caves.contract(), InfernoRl.SPACE to InfernoRl.contract(), Fog.SPACE to Fog.contract(), Bounty.SPACE to Bounty.contract(), Pit.SPACE to Pit.contract(), Sc.SPACE to Sc.contract(), Castle.SPACE to Castle.contract(), ClanWarsRl.SPACE to ClanWarsRl.contract(), Wild.SPACE to Wild.contract()),
    )

    /** What the last observation listed, for the next action's pointers. */
    class Tables(val npcs: List<NPC> = emptyList(), val objects: List<Scenery> = emptyList(), val items: List<GroundItem> = emptyList())

    private fun dist(a: Location, x: Int, y: Int) = max(abs(a.x - x), abs(a.y - y))
    private fun opts(o: Array<core.game.interaction.Option?>): List<Int> = o.indices.filter { o[it] != null && o[it]!!.name.isNotEmpty() && o[it]!!.name != "null" && !o[it]!!.name.equals("hidden", true) }

    fun tables(p: Player): Tables {
        val here = p.location
        val npcs = RegionManager.getLocalNPCs(here, RADIUS).filter { it.isActive && it.getShownNPC(p).name.let { n -> !n.isNullOrEmpty() && n != "null" } }
            .sortedWith(compareBy({ dist(here, it.location.x, it.location.y) }, { it.index })).take(K)
        val objects = ArrayList<Scenery>()
        for (x in here.x - OBJECT_RADIUS..here.x + OBJECT_RADIUS) for (y in here.y - OBJECT_RADIUS..here.y + OBJECT_RADIUS) {
            RegionManager.getObject(x, y, here.z)
            for (o in RegionManager.getRegionChunk(Location(x, y, here.z)).getObjects(x and 7, y and 7)) {
                if (o == null || !o.isRenderable || o.location.x != x || o.location.y != y) continue
                val shown = o.getChild(p) ?: o
                if (shown.name.isNullOrEmpty() || shown.name == "null" || opts(shown.interaction.options).isEmpty()) continue
                objects.add(o)
            }
        }
        objects.sortWith(compareBy({ dist(here, it.location.x, it.location.y) }, { it.location.x }, { it.location.y }, { it.id }))
        val items = ArrayList<GroundItem>()
        for (cx in ((here.x - RADIUS) shr 3)..((here.x + RADIUS) shr 3)) for (cy in ((here.y - RADIUS) shr 3)..((here.y + RADIUS) shr 3))
            for (g in RegionManager.getRegionChunk(Location(cx shl 3, cy shl 3, here.z)).items)
                if (g.isActive && dist(here, g.location.x, g.location.y) <= RADIUS && (!g.isPrivate || g.droppedBy(p))) items.add(g)
        items.sortWith(compareBy({ dist(here, it.location.x, it.location.y) }, { it.location.x }, { it.location.y }, { it.id }))
        return Tables(npcs, objects.take(K), items.take(K))
    }

    private fun fighting(n: NPC, p: Player) = (n.properties.combatPulse.getVictim() === p && n.properties.combatPulse.isAttacking) || n.getAttribute<Any?>("combat-attacker", null) === p
    private fun logc(n: Int) = ln(1.0 + n)

    /** The observation, as named flat lists of numbers in the contract's shapes. [counts]: the step's event sums. */
    fun observe(p: Player, e: Episodes.Episode, t: Tables, ev: DoubleArray, stepTicks: Int): Map<String, List<Double>> {
        val here = p.location; val a = e.task.anchor
        val victim = p.properties.combatPulse.getVictim()?.takeIf { p.properties.combatPulse.isAttacking }
        fun b(v: Boolean) = if (v) 1.0 else 0.0
        val self = listOf((here.x - a.x) / 64.0, (here.y - a.y) / 64.0, here.z / 3.0, p.skills.lifepoints / 99.0, p.skills.maximumLifepoints / 99.0,
            p.skills.prayerPoints / 99.0, p.settings.runEnergy / 100.0, b(p.settings.isRunToggled), b(p.walkingQueue.isMoving), b(p.pulseManager.hasPulseRunning()),
            b(p.properties.combatPulse.isAttacking), b(p.inCombat()),
            victim?.let { it.skills.lifepoints.toDouble() / max(1, it.skills.maximumLifepoints) } ?: 0.0,
            p.properties.currentCombatLevel / 126.0, p.inventory.freeSlots() / 28.0, stepTicks / 16.0)
        val skills = (0 until Skills.SKILLS_530).flatMap { // the 24 the policies were trained on: Dungeoneering is left out
            listOf(p.skills.getLevel(it) / 99.0, p.skills.getStaticLevel(it) / 99.0) }
        val inv = (0 until SLOTS).flatMap { s -> p.inventory[s]?.let { listOf(it.id.toDouble(), logc(it.amount)) } ?: listOf(0.0, 0.0) }
        val equip = (0 until 14).map { p.equipment[it]?.id?.toDouble() ?: 0.0 }
        val npcs = (0 until K).flatMap { i -> t.npcs.getOrNull(i)?.let { n -> val s = n.getShownNPC(p)
            listOf(1.0, s.id.toDouble(), (n.location.x - here.x) / 15.0, (n.location.y - here.y) / 15.0, n.skills.lifepoints.toDouble() / max(1, n.skills.maximumLifepoints),
                b(fighting(n, p)), b(s.interaction.options.any { it?.name.equals("Attack", true) })) } ?: List(7) { 0.0 } }
        val objects = (0 until K).flatMap { i -> t.objects.getOrNull(i)?.let { o -> val s = o.getChild(p) ?: o
            listOf(1.0, s.id.toDouble(), (o.location.x - here.x) / 15.0, (o.location.y - here.y) / 15.0, opts(s.interaction.options).size / 5.0) } ?: List(5) { 0.0 } }
        val items = (0 until K).flatMap { i -> t.items.getOrNull(i)?.let { g -> listOf(1.0, g.id.toDouble(), (g.location.x - here.x) / 15.0, (g.location.y - here.y) / 15.0, logc(g.amount)) } ?: List(5) { 0.0 } }
        val chat = Tools.dialogueBox(p)
        val choice = chat?.id?.takeIf { it in Tools.OPTION_MENUS }?.let { (it - 224) / 2 } ?: 0
        val ui = listOf(b(chat != null && choice == 0 && chat.id !in Tools.PICTURE_MENUS), choice / 5.0, b(p.interfaceManager.opened != null), b(chat?.id == 905 || chat?.id == 389 || chat?.id == 752))
        return linkedMapOf("self" to self, "skills" to skills, "inventory" to inv, "equipment" to equip, "npcs" to npcs, "objects" to objects, "items" to items, "ui" to ui, "events" to ev.toList())
    }

    fun privileged(p: Player, e: Episodes.Episode, t: Tables): List<Double> {
        val head = listOf(e.ticks.toDouble() / e.task.budget, (e.task.quest?.let { p.questRepository.getStage(it) } ?: 0) / 100.0, 0.0, (GameWorld.ticks % 600) / 600.0)
        val npcs = (0 until K).flatMap { i -> t.npcs.getOrNull(i)?.let { n -> listOf(n.skills.lifepoints / 99.0, n.skills.maximumLifepoints / 99.0, n.properties.currentCombatLevel / 126.0, if (n.respawnTick > GameWorld.ticks) 1.0 else 0.0) } ?: List(4) { 0.0 } }
        return head + npcs
    }

    /** Which actions are valid now: per head, and per target for the option heads. */
    fun masks(p: Player, t: Tables): Map<String, List<Int>> {
        fun b(v: Boolean) = if (v) 1 else 0
        val npcOpts = (0 until K).map { i -> t.npcs.getOrNull(i)?.let { opts(it.getShownNPC(p).interaction.options).size } ?: 0 }
        val objOpts = (0 until K).map { i -> t.objects.getOrNull(i)?.let { opts((it.getChild(p) ?: it).interaction.options).size } ?: 0 }
        val slotOpts = (0 until SLOTS).map { s -> p.inventory[s]?.let { opts(it.interaction.options).size } ?: 0 }
        val take = (0 until K).map { i -> t.items.getOrNull(i)?.let { g -> g.interaction.options.any { it?.name.equals("Take", true) } } ?: false }
        val chat = Tools.dialogueBox(p)
        val choices = chat?.id?.takeIf { it in Tools.OPTION_MENUS }?.let { (it - 224) / 2 } ?: 0
        val cont = chat != null && choices == 0 && chat.id !in Tools.PICTURE_MENUS
        val verb = listOf(1, 1, b(npcOpts.any { it > 0 }), b(objOpts.any { it > 0 }), b(take.any { it }), b(slotOpts.any { it > 0 }),
            b(objOpts.any { it > 0 } && p.inventory.toArray().any { it != null }), b(cont), b(choices > 0), 1)
        fun grid(n: List<Int>) = n.flatMap { c -> (0 until OPTIONS).map { b(it < c) } }
        return linkedMapOf("verb" to verb, "dir" to List(DIRS.size) { 1 }, "npc" to npcOpts.map { b(it > 0) }, "object" to objOpts.map { b(it > 0) }, "item" to take.map { b(it) },
            "slot" to (0 until SLOTS).map { b(p.inventory[it] != null) }, "npc_option" to grid(npcOpts), "object_option" to grid(objOpts), "slot_option" to grid(slotOpts),
            "choice" to (0 until OPTIONS).map { b(it < choices) })
    }

    /** Applies [act] (one integer per head) as the client's click; on the game thread. Returns what it did, or why not. */
    fun act(a: Agent, p: Player, t: Tables, act: List<Int>): String {
        val h = HEADS.keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        val verb = VERBS.getOrNull(head("verb")) ?: return "no such verb"
        fun nth(o: Array<core.game.interaction.Option?>) = opts(o).getOrNull(head("option"))
        when (verb) {
            "noop" -> return "noop"
            "walk" -> { val (dx, dy) = DIRS[head("dir").coerceIn(0, 7)]; a.send(Packet.WorldspaceWalk(p, p.location.x + dx * WALK, p.location.y + dy * WALK, false)) }
            "npc" -> { val n = t.npcs.getOrNull(head("npc"))?.takeIf { it.isActive } ?: return "no npc there"
                val i = nth(n.getShownNPC(p).interaction.options) ?: return "no such option"
                Tools.closeTalk(a, p); a.send(Packet.NpcAction(p, i, n.index)) }
            "object" -> { val o = t.objects.getOrNull(head("object")) ?: return "no object there"
                val i = nth((o.getChild(p) ?: o).interaction.options) ?: return "no such option"
                Tools.closeTalk(a, p); a.send(Packet.SceneryAction(p, i, o.id, o.location.x, o.location.y)) }
            "item" -> { val g = t.items.getOrNull(head("item"))?.takeIf { it.isActive } ?: return "no item there"
                val i = g.interaction.options.indexOfFirst { it?.name.equals("Take", true) }.takeIf { it >= 0 } ?: return "it cannot be taken"
                Tools.closeTalk(a, p); a.send(Packet.GroundItemAction(p, i, g.id, g.location.x, g.location.y)) }
            "inventory" -> { val s = head("slot"); val it = p.inventory[s] ?: return "empty slot"
                val i = nth(it.interaction.options) ?: return "no such option"
                Tools.closeTalk(a, p); a.send(Packet.ItemAction(p, i, it.id, s, 149, 0)) }
            "use_on_object" -> { val s = head("slot"); val it = p.inventory[s] ?: return "empty slot"
                val o = t.objects.getOrNull(head("object")) ?: return "no object there"
                Tools.closeTalk(a, p); a.send(Packet.UseWithScenery(p, it.id, s, o.id, o.location.x, o.location.y)) }
            "dialogue_continue" -> { val c = Tools.dialogueBox(p) ?: return "no dialogue"
                if (c.id in Tools.OPTION_MENUS || c.id in Tools.PICTURE_MENUS) return "the dialogue asks a question"
                a.send(Packet.ContinueOption(p, c.id, -1, -1, 132)) }
            "dialogue_choose" -> { val c = Tools.dialogueBox(p)?.takeIf { it.id in Tools.OPTION_MENUS } ?: return "no choice open"
                val i = head("option"); if (i >= (c.id - 224) / 2) return "no such choice"
                a.send(Packet.ContinueOption(p, c.id, i + 2, -1, 132)) }
            "run" -> p.settings.setRunToggled(!p.settings.isRunToggled)
        }
        return verb
    }
}

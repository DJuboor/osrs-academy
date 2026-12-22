package platform.rl

import content.minigame.inferno.Inferno
import content.minigame.inferno.InfernoRun
import content.minigame.inferno.Jal
import content.minigame.inferno.ZukFight
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.net.packet.`in`.Packet
import org.rs09.consts.Items
import platform.agent.Agent
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The Inferno as RL tasks, in a space of their own, `pvm_inferno`: OSRS's Inferno (content.minigame.inferno)
 * from any wave through TzKal-Zuk, staged by the agent layer's `inferno` fixture (platform.agent.BossStage) in the kit its
 * scripted test wins with: the zaryte crossbow with ruby dragon bolts (e) and an elysian, a toxic blowpipe to switch to,
 * Rigour, Saradomin brews, super restores and ranging potions.
 *
 * - `inferno`: the whole Inferno from wave 1 (env_reset's `wave`: any of 1-69) through Zuk. Won when he dies; each wave
 *   cleared pays a tenth of a kill.
 * - `zuk`: wave 69 alone: TzKal-Zuk, his glyph, his sets, Jad and the healers.
 *
 * What the policy sees: the player (its weapon and style too), ten monster slots (each kind one-hot, its health, where,
 * whether it fights the player or the glyph, a healer still healing, the style of its last swing and the ticks to its
 * next), Zuk's fight (the ticks to his blast, the glyph's place, way and pause, whether the player stands in its cover now
 * and where the glyph will be when he fires, the set timer and its pause, Jad called, enraged), the three supports, the
 * wave, the step's events and the ground. It acts with macro heads: attack a slot, the weapon (crossbow and elysian, or the
 * blowpipe), the style (rapid or longrange), the overhead, Rigour, a dose, Evoke, a two-tile step and a one-tile step.
 * Pays as Caves does (Boss.KILL, DEATH, DAMAGE, SUPPLY, TIME), the goal Zuk; a death is caught ([intercept]) and ends the
 * episode.
 */
object InfernoRl {
    const val SPACE = "pvm_inferno"
    const val RUN_TASK = "inferno"
    const val ZUK_TASK = "zuk"
    const val DEAD = "rl:inferno_dead"
    const val SLOTS = 10
    const val SUPPORTS = 3
    private const val WAVE_PAY = 0.1
    const val BLOWPIPE = 15703
    private const val ELYSIAN = 13742
    private val CROSSBOW = content.boss.nex.NexIds.ZARYTE_CROSSBOW

    /** The kinds a slot names, one-hot, in slot priority: the goal, the healers, the set and Jad, then the waves' strongest. */
    private val KINDS: List<Pair<String, Set<Int>>> = listOf("zuk" to setOf(Inferno.ZUK), "mejjak" to setOf(Inferno.MEJJAK),
        "hurkot" to setOf(Inferno.HURKOT, Inferno.ZUK_HURKOT), "jad" to setOf(Inferno.JAD, Inferno.ZUK_JAD), "zek" to setOf(Inferno.ZEK, Inferno.ZUK_ZEK),
        "xil" to setOf(Inferno.XIL, Inferno.ZUK_XIL), "imkot" to setOf(Inferno.IMKOT), "ak" to setOf(Inferno.AK), "akrek_mej" to setOf(Inferno.AK_MEJ),
        "akrek_xil" to setOf(Inferno.AK_XIL), "akrek_ket" to setOf(Inferno.AK_KET), "mejrah" to setOf(Inferno.MEJRAH), "nib" to setOf(Inferno.NIB))
    private fun kind(n: NPC) = KINDS.indexOfFirst { n.id in it.second }

    private val BREWS = listOf(Items.SARADOMIN_BREW4_6685, Items.SARADOMIN_BREW3_6687, Items.SARADOMIN_BREW2_6689, Items.SARADOMIN_BREW1_6691)
    private val RESTORES = listOf(Items.SUPER_RESTORE4_3024, Items.SUPER_RESTORE3_3026, Items.SUPER_RESTORE2_3028, Items.SUPER_RESTORE1_3030,
        Items.PRAYER_POTION4_2434, Items.PRAYER_POTION3_139, Items.PRAYER_POTION2_141, Items.PRAYER_POTION1_143)
    private val BOOSTS = listOf(Items.RANGING_POTION4_2444, Items.RANGING_POTION3_169, Items.RANGING_POTION2_171, Items.RANGING_POTION1_173,
        Items.SUPER_STRENGTH4_2440, Items.SUPER_STRENGTH3_157, Items.SUPER_STRENGTH2_159, Items.SUPER_STRENGTH1_161,
        Items.SUPER_ATTACK4_2436, Items.SUPER_ATTACK3_145, Items.SUPER_ATTACK2_147, Items.SUPER_ATTACK1_149)
    private val OVERHEADS = listOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)
    private val DIRS = listOf(0 to 2, 2 to 2, 2 to 0, 2 to -2, 0 to -2, -2 to -2, -2 to 0, -2 to 2)

    // ---- the tasks ----

    private fun task(name: String, wave: Int, budget: Int, what: String) = Episodes.Task(name, "$what, in the Inferno's zaryte crossbow kit " +
        "(ruby dragon bolts (e), an elysian, a toxic blowpipe with dragon darts to switch to, Rigour; Saradomin brews, super restores and " +
        "ranging potions; 99 combat stats and Prayer). Won when TzKal-Zuk dies. The space is `$SPACE`.",
        Inferno.OUTSIDE, 32, budget, mapOf("inferno" to mapOf("wave" to wave, "kit" to "zcb")),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = SPACE)
    private val run = task(RUN_TASK, 1, 80000, "The whole Inferno from wave 1 (env_reset's `wave`: any of 1-69) through TzKal-Zuk (69); each wave cleared pays $WAVE_PAY of a kill")
    private val zuk = task(ZUK_TASK, 69, 4000, "TzKal-Zuk (wave 69) alone: his glyph, his sets of a Jal-Xil and a Jal-Zek, JalTok-Jad at 480 and the Jal-MejJak at 240")
    val tasks = listOf(run, zuk)

    fun owns(task: Episodes.Task) = task.space == SPACE

    /** [fixture] with env_reset's `wave` (1-69) in place of the task's own start, and the player's loadout ([kit]: env_reset's
     *  kits) in place of its own kit. */
    fun fixture(task: Episodes.Task, fixture: Map<String, Any?>, params: Map<String, Any?>, kit: Duel.Build? = null): Map<String, Any?> {
        val f = fixture["inferno"] as? Map<*, *> ?: return fixture
        return if (!owns(task)) fixture else fixture + mapOf("inferno" to f + listOfNotNull((params["wave"] as? Int)?.let { "wave" to it }, kit?.let { "kit" to it }))
    }

    // ---- the space ----

    private val SLOT_COLS = listOf("present") + KINDS.map { it.first } + listOf("hitpoints", "dx", "dy", "distance", "attacking_you",
        "attacking_glyph", "healing", "swing_melee", "swing_ranged", "swing_magic", "next_attack")
    val OBS = listOf(
        Caves.Entry("self", listOf("hitpoints", "prayer", "protect_melee", "protect_missiles", "protect_magic", "rigour_on", "brew_doses",
            "restore_doses", "boost_doses", "special", "dx", "dy", "attacking", "ranged", "defence", "blowpipe", "longrange", "special_on"),
            "the player: hitpoints / 99, prayer / 99, its overheads and Rigour on, brew doses / 48, restore doses / 40, ranging doses / 8, " +
                "special / 100, where it stands from the arena's start / 32, attacking, its ranged and defence levels now / 99, the blowpipe " +
                "worn (else the crossbow), longrange (else rapid), Evoke readied"),
        Caves.Entry("npcs", (1..SLOTS).flatMap { i -> SLOT_COLS.map { "npc${i}_$it" } },
            "$SLOTS monster slots, Zuk first, then healers, the set and Jad, then the waves' strongest, the nearer first among one kind: " +
                "present, the kind one-hot (${KINDS.joinToString { it.first }}), its hitpoints / its max, dx and dy from the player / 16, " +
                "the distance / 16, whether it fights the player, whether it fights the glyph, a healer still healing (not yet hit), its " +
                "last swing's style one-hot, the ticks to its next swing / 8. The attack head's k names slot k."),
        Caves.Entry("zuk", listOf("present", "hitpoints", "ticks_to_blast", "glyph_present", "glyph_hitpoints", "glyph_dx", "glyph_dy", "blast_glyph_dx", "glyph_dir",
            "glyph_pause", "covered", "covered_at_blast", "set_ticks", "set_paused", "jad_called", "enraged"),
            "TzKal-Zuk's fight: he is up, his hitpoints / 1200, the ticks to his next blast / 10, the glyph up, its hitpoints / 600, its " +
                "x and y from the player's / 16 (its cover the five tiles from 1 west of it to 3 east, 2 to 4 south), its x when the blast is read from the player's / 16, its way (+1 east, -1 west, 0 resting), its rest's ticks left / 5, the player behind it now, the " +
                "player where it will cover him when the blast is read, the ticks to the next set / 350, the set timer paused (600 until " +
                "Jad), Jad called, enraged (at 240)"),
        Caves.Entry("supports", (1..SUPPORTS).flatMap { i -> listOf("present", "hitpoints", "dx", "dy").map { "support${i}_$it" } },
            "the three supports: standing, hitpoints / max, dx and dy of their south-west tile from the player / 16"),
        Caves.Entry("fight", listOf("wave", "monsters_left", "progress", "goal_hitpoints"),
            "the wave / 69, its monsters left / 9, ticks into the episode / its budget, Zuk's hitpoints / 1200 (0 before he is up)"),
        Caves.Entry("events", listOf("damage_dealt", "damage_taken", "step_ticks", "kills", "drank"),
            "the step's damage to Zuk / 50, damage taken / 50, ticks / 8, kills, doses drunk"),
        Caves.Entry("terrain", Terrain.COLUMNS, "the ground around the player against the monster it attacks, else the nearest (Terrain): " + Terrain.DOC),
        Caves.Entry(LoadoutHeads.ENTRY, LoadoutHeads.COLUMNS, LoadoutHeads.DOC), Caves.Entry(BuildView.ENTRY, BuildView.COLUMNS, BuildView.DOC))
    val PRIVILEGED = Caves.Entry("privileged", listOf("goal_hitpoints_exact", "hitpoints_exact"), "for a critic only: Zuk's hitpoints and the player's, exact / 1000")
    val HEADS: Map<String, Int> = linkedMapOf("attack" to 2 + SLOTS, "weapon" to 3, "style" to 3, "prayer" to 5, "boost" to 3, "consume" to 4, "special" to 2,
        "move" to 9, "tile" to Terrain.HEAD) + LoadoutHeads.HEADS
    val sizes: Pair<Int, Int> = (OBS.sumOf { it.n } + PRIVILEGED.n) to HEADS.values.sum()

    fun contract(): Map<String, Any?> = linkedMapOf(
        "observation" to OBS.map { linkedMapOf("name" to it.name, "shape" to listOf(it.n), "id_columns" to emptyList<Int>(), "partial" to true, "doc" to it.doc, "columns" to it.columns) },
        "privileged" to listOf(linkedMapOf("name" to PRIVILEGED.name, "shape" to listOf(PRIVILEGED.n), "doc" to PRIVILEGED.doc)),
        "actions" to linkedMapOf("heads" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "n" to n) },
            "doc" to "act is one integer per head, every head read each step, applied in the order consume, weapon, style, prayer, boost, " +
                "special, move, attack. attack k (1-$SLOTS): attack slot k's monster with the weapon worn (a no-op while already attacking it); ${SLOTS + 1}: hold, the attack stopped where the player stands (a click on its own tile). " +
                "weapon 1: the zaryte crossbow and elysian, 2: the blowpipe (two-handed). style 1: rapid, 2: longrange. prayer 1-3: protect " +
                "from melee, missiles, magic on; 4: every overhead off. boost 1: Rigour on, 2: off. consume 1: a Saradomin brew dose, 2: a super " +
                "restore dose, 3: a ranging dose; one a step, as the drink clock allows. special 1: Evoke readied (the crossbow's special, 75%). " +
                "move k (1-8): a walk to two tiles north, north-east, east, south-east, south, south-west, west, north-west; it breaks an attack " +
                "off. tile 1-8: a step to the tile next to the player that way, taken as a move is when move is 0. " + LoadoutHeads.HEADS_DOC + ". It shuts weapon, style and consume, which these heads do."),
        "masks" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "shape" to listOf(n)) })

    // ---- a fight ----

    class Fight(val task: Episodes.Task) {
        var slots: List<NPC> = emptyList()
        var zuk: NPC? = null
        /** Zuk's lowest hitpoints yet: damage pays only below it (a MejJak's heal and its re-damage pay nothing twice). */
        var goalHp = 1200
        var wave = 0
        var kc = 0
        var doses = 0
        var dealt = 0; var taken = 0; var kills = 0; var waves = 0; var drank = 0
        /** the player's loadout (env_reset's kits), null in the task's own kit; what the loadout and build entries read either way */
        var kit: LoadoutHeads.Kit? = null
        var shown: LoadoutHeads.Kit? = null
        var food = 0
    }

    private val fights = java.util.WeakHashMap<Episodes.Episode, Fight>()
    fun fight(e: Episodes.Episode): Fight? = fights[e]

    /** A death in the arena (game thread, ArenaZone.startDeath): a training episode's is caught and ends it; true when caught. */
    @JvmStatic
    fun intercept(e: Entity): Boolean {
        if (e !is Player || Env.episode(e.username.lowercase().replace(' ', '_'))?.takeIf { !it.seat }?.task?.let { owns(it) } != true) return false
        if (!dead(e)) e.setAttribute(DEAD, GameWorld.ticks)
        e.properties.combatPulse.stop(); e.pulseManager.clear()
        for (n in RegionManager.getLocalNPCs(e.location, 32)) if (n.properties.combatPulse.getVictim() === e) n.properties.combatPulse.stop()
        return true
    }

    fun dead(p: Player) = p.getAttribute<Int?>(DEAD, null) != null

    private fun run(p: Player): InfernoRun? = Inferno.run(p)
    private fun alive(n: NPC?) = n != null && n.isActive && !DeathTask.isDead(n) && n.skills.lifepoints > 0
    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))
    private fun b(v: Boolean) = if (v) 1.0 else 0.0
    private fun doses(p: Player, ids: List<Int>) = ids.withIndex().sumOf { (i, id) -> p.inventory.getAmount(id) * (4 - i % 4) }
    private fun piped(p: Player) = p.equipment[EquipmentContainer.SLOT_WEAPON]?.id == BLOWPIPE
    private fun longrange(p: Player) = p.properties.attackStyle?.style == WeaponInterface.STYLE_LONG_RANGE
    private fun unlocked(p: Player, t: PrayerType) = p.skills.getStaticLevel(core.game.node.entity.skill.Skills.PRAYER) >= t.level &&
        (t != PrayerType.RIGOR || p.getAttribute("/save:prayer:rigor", false))

    /** The fight's monsters now, in slot order: Zuk's and the wave's (not the glyph, not a support). */
    private fun npcs(p: Player): List<NPC> {
        val r = run(p) ?: return emptyList()
        val z = r.zuk
        val all = (r.monsters + (z?.minions ?: emptyList()) + listOfNotNull(z?.zuk)).distinct().filter { alive(it) && kind(it) >= 0 }
        return all.sortedWith(compareBy({ kind(it) }, { cheb(it.location, p.location) })).take(SLOTS)
    }

    fun begin(e: Episodes.Episode, p: Player, stepTicks: Int = 0): Map<String, Any?> {
        p.removeAttribute(DEAD)
        p.settings.setRunToggled(true) // a player runs in the Inferno, as the kernel's does (zuk.rs): every start, a restart's too (which turns run off)
        val f = Fight(e.task)
        fights[e] = f
        f.kit = e.kit?.let { LoadoutHeads.Kit(it) }
        LoadoutHeads.begin(e, p)
        f.shown = f.kit ?: LoadoutHeads.own(p, PrayerType.RIGOR)
        f.food = f.kit?.let { LoadoutHeads.foods(p, it) } ?: 0
        f.kc = Inferno.killCount(p)
        f.doses = doses(p, BREWS + RESTORES + BOOSTS)
        f.wave = run(p)?.wave ?: 0
        run(p)?.let { Rolls.area(it.regionIds, p) } // its monsters draw from the player's rolls when it has them (env_reset's rolls)
        look(f, p)
        return arrays(e, f, p, DoubleArray(OBS.first { it.name == "events" }.n))
    }

    private fun look(f: Fight, p: Player) {
        f.slots = npcs(p)
        val z = run(p)?.zuk?.zuk
        if (z != null && z !== f.zuk) { f.zuk = z; f.goalHp = z.skills.lifepoints }
    }

    fun masks(p: Player, f: Fight): Map<String, List<Int>> {
        val dead = dead(p)
        fun open(v: Boolean) = if (v && !dead) 1 else 0
        val attack = listOf(1) + (0 until SLOTS).map { open(f.slots.getOrNull(it)?.let { n -> alive(n) && !n.isInvisible } == true) } +
            open(p.properties.combatPulse.isAttacking || p.walkingQueue.hasPath())
        val points = p.skills.prayerPoints > 0
        val k = f.kit
        val loadout = LoadoutHeads.masks(p, k, dead, attack.subList(1, 1 + SLOTS).any { it == 1 })
        // a loadout's gear, stances and potions have heads of their own
        val weapon = listOf(1, open(k == null && piped(p) && p.inventory.contains(CROSSBOW, 1)), open(k == null && !piped(p) && p.inventory.contains(BLOWPIPE, 1)))
        val style = listOf(1, open(k == null && longrange(p)), open(k == null && !longrange(p)))
        val drinks = k == null && Duel.canDrink(p)
        val prayer = listOf(1) + OVERHEADS.map { open(points && unlocked(p, if (k == null) it else content.skill.prayer.AncientCurses.inOpenBook(p, it))) } + 1
        val boost = listOf(1, open(points && (if (k == null) unlocked(p, PrayerType.RIGOR) else (0..2).any { LoadoutHeads.boost(p, k, it).first })), 1)
        val consume = listOf(1, open(drinks && doses(p, BREWS) > 0), open(drinks && doses(p, RESTORES) > 0),
            open(drinks && doses(p, BOOSTS) > 0))
        val special = listOf(1, if (k != null) open(LoadoutHeads.specials(p)) else open(!piped(p) && p.settings.specialEnergy >= 75 && !p.settings.isSpecialToggled))
        val move = listOf(1) + DIRS.map { open(true) }
        return linkedMapOf("attack" to attack, "weapon" to weapon, "style" to style, "prayer" to prayer, "boost" to boost, "consume" to consume,
            "special" to special, "move" to move, "tile" to Terrain.masks(p.location, !dead)) + loadout
    }

    /** Applies [act] (one integer per head; game thread). Returns what it did. */
    fun act(a: Agent, p: Player, e: Episodes.Episode, act: List<Int>): String {
        if (dead(p)) return "dead"
        val f = fights[e] ?: return "no fight"
        val h = HEADS.keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        val did = ArrayList<String>()
        val kit = f.kit
        if (kit == null) when (head("consume")) {
            1 -> if (Duel.sip(a, p, BREWS)) did.add("brew")
            2 -> if (Duel.sip(a, p, RESTORES)) did.add("restore")
            3 -> if (Duel.sip(a, p, BOOSTS)) did.add("boost potion")
        }
        if (kit == null) when (head("weapon")) {
            1 -> if (piped(p) && Duel.click(a, p, listOf(CROSSBOW), "Wield")) { Duel.click(a, p, listOf(ELYSIAN), "Wear", "Wield"); did.add("crossbow") }
            2 -> if (!piped(p) && Duel.click(a, p, listOf(BLOWPIPE), "Wield")) did.add("blowpipe")
        }
        if (kit == null) when (head("style")) {
            1 -> { p.properties.attackStyle = WeaponInterface.AttackStyle(WeaponInterface.STYLE_RAPID, WeaponInterface.BONUS_RANGE); did.add("rapid") }
            2 -> { p.properties.attackStyle = WeaponInterface.AttackStyle(WeaponInterface.STYLE_LONG_RANGE, WeaponInterface.BONUS_RANGE); did.add("longrange") }
        }
        // its gear, food and potions; a click of theirs takes the attack off: its own click goes in behind them
        val was = p.properties.combatPulse.let { if (it.isAttacking) it.getVictim() as? NPC else null }
        val clicked = kit != null && LoadoutHeads.outfit(a, p, kit, ::head, did)
        fun book(t: PrayerType) = if (kit == null) t else content.skill.prayer.AncientCurses.inOpenBook(p, t)
        when (val pr = head("prayer")) {
            in 1..3 -> book(OVERHEADS[pr - 1]).let { if (!p.prayer.get(it) && p.skills.prayerPoints > 0 && unlocked(p, it)) p.prayer.toggle(it); did.add("pray ${it.name.lowercase()}") }
            4 -> { OVERHEADS.map(::book).filter { p.prayer.get(it) }.forEach { p.prayer.toggle(it) }; did.add("overheads off") }
        }
        if (kit != null) {
            val style = LoadoutHeads.styleOf(p, kit, ::head)
            when (head("boost")) { 1 -> LoadoutHeads.pray(p, kit, style, true); 2 -> (0..2).forEach { LoadoutHeads.pray(p, kit, it, false) } }
            LoadoutHeads.extras(a, p, kit, ::head, did)
        } else when (head("boost")) {
            1 -> if (!p.prayer.get(PrayerType.RIGOR) && p.skills.prayerPoints > 0 && unlocked(p, PrayerType.RIGOR)) { p.prayer.toggle(PrayerType.RIGOR); did.add("rigour") }
            2 -> if (p.prayer.get(PrayerType.RIGOR)) { p.prayer.toggle(PrayerType.RIGOR); did.add("rigour off") }
        }
        if (kit == null && head("special") == 1 && !piped(p) && p.settings.specialEnergy >= 75 && !p.settings.isSpecialToggled) { p.settings.setSpecialToggled(true); did.add("evoke") }
        val m = head("move")
        if (m in 1..DIRS.size) {
            val (dx, dy) = DIRS[m - 1]
            a.send(Packet.WorldspaceWalk(p, p.location.x + dx, p.location.y + dy, false))
            did.add("move $m")
            return did.joinToString(", ")
        }
        val to = Terrain.tile(p.location, head("tile"))
        if (to != null) {
            a.send(Packet.WorldspaceWalk(p, to.x, to.y, false))
            did.add("tile ${head("tile")}")
            return did.joinToString(", ")
        }
        val k = head("attack")
        if (kit != null && k <= SLOTS) {
            val n = f.slots.getOrNull(k - 1)?.takeIf { alive(it) }
            if (LoadoutHeads.cast(a, p, kit, head("cast"), n, did)) return did.joinToString(", ")
            if (clicked) { (n ?: was)?.let { a.send(core.net.packet.`in`.Packet.PlayerAttack(p, it)) }; return did.joinToString(", ") }
        }
        if (k in 1..SLOTS) {
            val n = f.slots.getOrNull(k - 1)?.takeIf { alive(it) && !it.isInvisible }
            if (n != null) {
                val pc = p.properties.combatPulse
                if (!(pc.isAttacking && pc.getVictim() === n)) p.attack(n)
                did.add("attack $k")
            }
        }
        if (k == SLOTS + 1) { p.properties.combatPulse.stop(); p.walkingQueue.reset(); did.add("hold") }
        return if (did.isEmpty()) "noop" else did.joinToString(", ")
    }

    /** A step's result (game thread): what it paid, the next observation. */
    fun settle(e: Episodes.Episode, p: Player?, stepTicks: Int, did: String, taken: Int, kinds: List<String>): Map<String, Any?> {
        val f = fights[e]!!
        e.steps++; e.ticks += stepTicks
        val info = linkedMapOf<String, Any?>("did" to did, "steps" to e.steps, "ticks" to e.ticks, "events" to kinds)
        if (p == null) { e.done = true; return linkedMapOf("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to true, "truncated" to false, "info" to info + mapOf("offline" to true, "success" to false, "return" to e.returned)) }
        look(f, p)
        val killed = Inferno.killCount(p) > f.kc
        val z = f.zuk
        val now = if (killed) 0 else if (alive(z)) z!!.skills.lifepoints else f.goalHp
        val dealt = max(0, f.goalHp - now)
        f.goalHp = min(f.goalHp, now)
        val r = run(p)
        val wave = r?.wave ?: if (killed) 70 else f.wave
        val cleared = max(0, min(wave, 69) - f.wave)
        f.wave = max(f.wave, wave)
        val kills = kinds.count { it == "kill" }
        val doses = doses(p, BREWS + RESTORES + BOOSTS)
        val drank = max(0, f.doses - doses)
        f.doses = doses
        val food = f.kit?.let { LoadoutHeads.foods(p, it) } ?: 0
        val ate = max(0, f.food - food)
        f.food = food
        f.dealt += dealt; f.taken += taken; f.kills += kills; f.waves += cleared; f.drank += drank
        val died = dead(p) || "died" in kinds
        val gone = !killed && !died && r == null
        val parts = linkedMapOf("kill" to if (killed) Boss.KILL else 0.0, "waves" to WAVE_PAY * Boss.KILL * cleared,
            "damage" to Boss.DAMAGE * dealt / 1200.0, "taken" to -Boss.DAMAGE * taken / 99.0, "death" to if (died) Boss.DEATH else 0.0,
            "supplies" to Boss.SUPPLY * (ate + drank), "time" to Boss.TIME * stepTicks)
        val reward = parts.values.sum()
        val terminated = killed || died || gone
        val truncated = !terminated && e.ticks >= e.task.budget
        e.done = terminated || truncated
        e.returned += reward
        info["success"] = killed; info["return"] = e.returned; info["parts"] = parts; info["dealt"] = dealt; info["taken"] = taken
        if (gone) info["left_fight"] = true
        if (e.done) info["fight"] = record(e, f, p, killed, died, truncated) + ("ended" to when {
            killed -> "TzKal-Zuk killed"
            died -> "death"
            gone -> "left the Inferno"
            else -> "the run's budget"
        })
        val ev = doubleArrayOf(dealt / 50.0, taken / 50.0, stepTicks / 8.0, kills.toDouble(), drank.toDouble())
        return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays(e, f, p, ev) +
            linkedMapOf("reward" to reward, "terminated" to terminated, "truncated" to truncated, "info" to info)
    }

    private fun record(e: Episodes.Episode, f: Fight, p: Player?, killed: Boolean, died: Boolean, timeout: Boolean): Map<String, Any?> =
        linkedMapOf("killed" to killed, "died" to died, "timeout" to timeout, "ticks" to e.ticks, "wave" to f.wave, "waves_cleared" to f.waves,
            "zuk_left" to (if (killed) 0 else f.goalHp) / 1200.0, "dealt_zuk" to f.dealt, "taken" to f.taken, "kills" to f.kills,
            "doses_used" to f.drank, "hitpoints_left" to p?.skills?.lifepoints)

    fun summary(e: Episodes.Episode, p: Player?): Map<String, Any?> =
        fights[e]?.let { record(e, it, p, killed = false, died = false, timeout = true) } ?: emptyMap()

    private fun arrays(e: Episodes.Episode, f: Fight, p: Player, ev: DoubleArray): Map<String, Any?> {
        val t = GameWorld.ticks
        val at = p.location
        val r = run(p)
        val origin = r?.local(Inferno.START.x, Inferno.START.y) ?: e.anchor
        val self = listOf(p.skills.lifepoints / 99.0, p.skills.prayerPoints / 99.0) + OVERHEADS.map { b(p.prayer.get(it)) } + b(f.kit?.let { LoadoutHeads.boosting(p, it) } ?: p.prayer.get(PrayerType.RIGOR)) +
            listOf(doses(p, BREWS) / 48.0, doses(p, RESTORES) / 40.0, doses(p, BOOSTS) / 8.0, p.settings.specialEnergy / 100.0,
                (at.x - origin.x) / 32.0, (at.y - origin.y) / 32.0, b(p.properties.combatPulse.isAttacking),
                p.skills.getLevel(core.game.node.entity.skill.Skills.RANGE) / 99.0, p.skills.getLevel(core.game.node.entity.skill.Skills.DEFENCE) / 99.0,
                b(piped(p)), b(longrange(p)), b(p.settings.isSpecialToggled))
        val zf: ZukFight? = r?.zuk
        val glyph = zf?.glyph?.takeIf { alive(it) }
        val npcs = (0 until SLOTS).flatMap { i ->
            val n = f.slots.getOrNull(i)?.takeIf { alive(it) }
            if (n == null) List(SLOT_COLS.size) { 0.0 } else {
                val k = kind(n)
                val victim = n.properties.combatPulse.getVictim()
                val healing = if (n.id == Inferno.MEJJAK) zf?.isHealing(n) == true else n.getAttribute<NPC?>(Jal.HEALING, null) != null
                val swing = n.getAttribute<content.minigame.inferno.JalSwing?>(Jal.SWING, null)?.current?.style
                listOf(1.0) + KINDS.indices.map { b(it == k) } + listOf(n.skills.lifepoints.toDouble() / max(1, n.skills.maximumLifepoints),
                    (n.location.x - at.x) / 16.0, (n.location.y - at.y) / 16.0, cheb(n.location, at) / 16.0,
                    b(victim === p), b(glyph != null && victim === glyph), b(healing),
                    b(swing == CombatStyle.MELEE), b(swing == CombatStyle.RANGE), b(swing == CombatStyle.MAGIC),
                    max(0, n.properties.combatPulse.getNextAttack() - t) / 8.0)
            }
        }
        val z = zf?.zuk?.takeIf { alive(it) }
        val row = r?.local(0, ZukFight.SHIELD_Y.first)?.y ?: 0
        val dt = if (zf != null) max(0, zf.nextAttack - t) else 0
        fun covers(gx: Int) = at.x - gx in -1..3 && at.y - row in 0..2
        val zuk = if (zf == null || z == null) List(16) { 0.0 } else listOf(1.0, z.skills.lifepoints / 1200.0, dt / 10.0, b(glyph != null),
            (glyph?.skills?.lifepoints ?: 0) / 600.0, ((glyph?.location?.x ?: at.x) - at.x) / 16.0, ((glyph?.location?.y ?: at.y) - at.y) / 16.0, (if (glyph == null) 0 else zf.glyphXIn(dt) - at.x) / 16.0,
            if (glyph == null || zf.glyphPause > 0) 0.0 else zf.glyphDir.toDouble(), zf.glyphPause / 5.0,
            b(zf.shielded()), b(glyph != null && covers(zf.glyphXIn(dt))), max(0, zf.setAt - t) / 350.0, b(zf.setPaused), b(zf.jadCalled), b(zf.enraged))
        val sups = (0 until SUPPORTS).flatMap { i -> r?.supports?.getOrNull(i)?.takeIf { alive(it.npc) }?.let { s ->
            listOf(1.0, s.npc.skills.lifepoints.toDouble() / max(1, s.npc.skills.maximumLifepoints), (s.sw.x - at.x) / 16.0, (s.sw.y - at.y) / 16.0) } ?: List(4) { 0.0 } }
        val fight = listOf(f.wave / 69.0, (r?.monsters?.count { alive(it) } ?: 0) / 9.0, e.ticks.toDouble() / e.task.budget, (z?.skills?.lifepoints ?: 0) / 1200.0)
        val foe = (p.properties.combatPulse.getVictim() as? NPC)?.takeIf { alive(it) && it in f.slots } ?: f.slots.filter { alive(it) }.minByOrNull { cheb(it.location, at) }
        val reach = f.kit?.let { LoadoutHeads.range(p, it) } ?: if (piped(p)) (if (longrange(p)) 7 else 5) else (if (longrange(p)) 10 else 8)
        val terrain = Terrain.view(at, foe?.let { it.location to it.size() }, reach).toMutableList()
        if (foe != null) for (k in 0..8) { // the Inferno's own sight (Inferno.sees) in the view's foe_sight and reach
            val t = if (k == 0) at else at.transform(Terrain.COMPASS[k - 1].first, Terrain.COMPASS[k - 1].second, 0)
            val m = foe.location; val s = foe.size()
            val x = t.x.coerceIn(m.x, m.x + s - 1); val y = t.y.coerceIn(m.y, m.y + s - 1)
            val off = max(abs(x - t.x), abs(y - t.y))
            val sees = off > 0 && Inferno.ray(t.x, t.y, x, y)
            terrain[k * Terrain.BITS.size + 2] = b(sees)
            if (reach > 0) terrain[k * Terrain.BITS.size + 4] = b(sees && off <= reach)
        }
        val obs = linkedMapOf("self" to self, "npcs" to npcs, "zuk" to zuk, "supports" to sups, "fight" to fight, "events" to ev.toList(), "terrain" to terrain,
            LoadoutHeads.ENTRY to LoadoutHeads.view(p, f.shown!!), BuildView.ENTRY to LoadoutHeads.build(p, f.shown!!, foe))
        return linkedMapOf("obs" to obs, "mask" to masks(p, f), "privileged" to listOf((z?.skills?.lifepoints ?: 0) / 1000.0, p.skills.lifepoints / 1000.0))
    }
}

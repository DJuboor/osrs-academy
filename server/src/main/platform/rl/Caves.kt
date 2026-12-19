package platform.rl

import content.area.tzhaar.TzhaarFightCaveNPC
import content.area.tzhaar.TzhaarFightCavesPlugin
import content.area.wilderness.CorpAreaController
import content.area.wilderness.CorporealBeastNPC
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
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
 * The survival fights: TzTok-Jad, the Fight Cave's last waves, and the Corporeal Beast, as RL tasks in one
 * space of their own, `pvm_survival`. Each starts from the agent layer's boss fixtures (platform.agent.BossStage), so a
 * reset is the game's own: a Fight Cave of the player's own at the wave, or the beast's lair.
 *
 * - `jad`: wave 63, TzTok-Jad alone, in the 2009 ranged kit; his healers come at half health. Won when he dies.
 * - `caves_late`: waves 60 to 63 in the blood kit (a rune crossbow, and blood barrage to heal on the small ones), on
 *   through Jad. Won when he dies; each wave cleared pays a tenth of a kill.
 * - `caves`: the whole Fight Cave from wave 1 (env_reset's `wave`: any start wave) through Jad in the ranged kit, its
 *   supplies carried through every wave. Won when Jad dies; each wave cleared pays a tenth of a kill.
 * - `corp`: the Corporeal Beast in the melee kit (a Zamorakian spear). Won when he dies (rare for one player: the damage
 *   term is most of what it pays). One fight in a world: the lair is the real one.
 *
 * What the policy sees is engineered, not pixels: the player, eight NPC slots (each kind one-hot, its health, where, whether
 * it fights the player, a healer's distraction), Jad's telegraph (the style of the swing on its way and the ticks to its
 * landing: TzhaarFightCaveNPC.JAD_HIT_DELAY after the animation, the prayer read when it lands), the healers, the beast
 * (his core, whether it is in the air, the splash's tiles and the ticks to each landing), the wave, and the step's events.
 * It acts with macro heads: attack (a slot's NPC with the main weapon, or blood barrage at it), the overhead, the boost
 * prayer, a consumable, and a two-tile step in one of eight directions.
 *
 * Pays as boss_seat prices a fight (Boss.KILL, DEATH, DAMAGE, SUPPLY, TIME): the kill, the damage share of the goal's
 * hitpoints, a death, supplies, time, and the damage taken at DAMAGE a full 99 hitpoints. A death in these fights starts
 * no death sequence (TzhaarFightCavesPlugin's and CorpAreaController's hooks call [intercept]): the episode ends there.
 */
object Caves {
    const val SPACE = "pvm_survival"
    const val JAD_TASK = "jad"
    const val LATE_TASK = "caves_late"
    const val RUN_TASK = "caves"
    const val CORP_TASK = "corp"
    /** The tick a player's death in one of these fights was caught. */
    const val DEAD = "rl:survival_dead"
    /** The tick a cave's or a boss fight's player started over (Env's restart, before that tick's pulses): a hit swung
     *  or sent at it in an earlier tick never lands in the next episode (CombatPulse, ImpactHandler.manualHit), as the
     *  kernel's restart drops it (a Jad kill's healers hit the next cave's player; a brother's spell in flight hits a
     *  seat back in the Six's fight). One swung in the restart's own tick, after it, lands. */
    const val RESTART = "rl:survival_restart"
    /** The prayer Tz-Kih's hits drained this episode (TzhaarFightCaveNPC: the damage + 1 a hit, met or not). */
    const val DRAINED = "rl:kih_drained"

    const val SLOTS = 8
    const val SPLASHES = 5
    private const val JAD = 2745
    private const val HEALER = 2746
    private const val CORP = 8133
    private const val CORE = 8127
    private const val BARRAGE = 7 // blood barrage's button on the Ancient book
    private const val WAVE_PAY = 0.1
    /** fight's wave_ticks: the ticks a wave's clock counts to 1 (rs_rl.fast's --caves-wave-deadline of caves-fast-3; kernel jad::WAVE_CLOCK) */
    const val WAVE_CLOCK = 500

    /** The NPC kinds a slot names, one-hot, in the order of a slot's priority: the goal first, the healers, the strongest. */
    private val KINDS: List<Pair<String, Set<Int>>> = listOf("jad" to setOf(JAD), "yt_hurkot" to setOf(HEALER), "ket_zek" to setOf(2743, 2744, TzhaarFightCavesPlugin.PALE_KET_ZEK),
        "yt_mejkot" to setOf(2741, 2742), "tok_xil" to setOf(2739, 2740), "tz_kek" to setOf(2736, 2737), "tz_kek_small" to setOf(2738),
        "tz_kih" to setOf(2734, 2735), "corp" to setOf(CORP), "core" to setOf(CORE))
    private fun kind(n: NPC) = KINDS.indexOfFirst { n.id in it.second }

    private val SHARKS = listOf(Items.SHARK_385)
    private val BREWS = listOf(Items.SARADOMIN_BREW4_6685, Items.SARADOMIN_BREW3_6687, Items.SARADOMIN_BREW2_6689, Items.SARADOMIN_BREW1_6691)
    private val RESTORES = listOf(Items.SUPER_RESTORE4_3024, Items.SUPER_RESTORE3_3026, Items.SUPER_RESTORE2_3028, Items.SUPER_RESTORE1_3030,
        Items.PRAYER_POTION4_2434, Items.PRAYER_POTION3_139, Items.PRAYER_POTION2_141, Items.PRAYER_POTION1_143)
    private val BOOSTS = listOf(Items.RANGING_POTION4_2444, Items.RANGING_POTION3_169, Items.RANGING_POTION2_171, Items.RANGING_POTION1_173,
        Items.SUPER_STRENGTH4_2440, Items.SUPER_STRENGTH3_157, Items.SUPER_STRENGTH2_159, Items.SUPER_STRENGTH1_161,
        Items.SUPER_ATTACK4_2436, Items.SUPER_ATTACK3_145, Items.SUPER_ATTACK2_147, Items.SUPER_ATTACK1_149)
    private val OVERHEADS = listOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)
    /** move k (1-8): two tiles that way. */
    private val DIRS = listOf(0 to 2, 2 to 2, 2 to 0, 2 to -2, 0 to -2, -2 to -2, -2 to 0, -2 to 2)

    // ---- the tasks ----

    private val CAVE_ANCHOR = Location.create(2438, 5169, 0)
    private val CORP_ANCHOR = Location.create(2990, 4384, 2)

    private val jad = Episodes.Task(JAD_TASK, "TzTok-Jad alone at the Fight Cave's wave 63, in a cave of the player's own, in the 2009 ranged kit (rune " +
        "crossbow and diamond bolts (e), black d'hide, a ranging potion, nine Saradomin brews, eighteen super restores; 99 combat stats and Prayer): " +
        "his ranged and magic land ${TzhaarFightCaveNPC.JAD_HIT_DELAY} ticks after his animation and the right overhead then blocks them whole; four " +
        "Yt-HurKot come at his half health to heal him 5 a swing until hit. Won when he dies. The space is `$SPACE`.",
        CAVE_ANCHOR, 16, 1500, mapOf("fightCaves" to mapOf("wave" to 63, "kit" to "ranged")),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = SPACE)
    private val late = Episodes.Task(LATE_TASK, "The Fight Cave from wave 60 on through TzTok-Jad (63), in a cave of the player's own, in the 2009 " +
        "ranged kit on the Ancient book with runes for 200 blood barrages to heal on the small monsters (fifteen super restores in place of " +
        "eighteen). Won when Jad dies; each wave cleared pays $WAVE_PAY of a kill. The space is `$SPACE`.",
        CAVE_ANCHOR, 16, 5000, mapOf("fightCaves" to mapOf("wave" to 60, "kit" to "blood")),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = SPACE)
    private val corp = Episodes.Task(CORP_TASK, "The Corporeal Beast in his lair, alone, in the 2009 melee kit (a Zamorakian spear, whose stab " +
        "lands whole; supers, prayer potions, brews, restores, sharks; Piety): his melee, his magic and draining magic (protect from magic takes " +
        "40% off), the splash on a tile and four copies near it, the stomp under him, and the dark energy core that leeches to heal him and leaps " +
        "between players. Won when he dies. One fight in a world (the real lair). The space is `$SPACE`.",
        CORP_ANCHOR, 24, 3000, mapOf("corp" to mapOf("kit" to "melee")),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = SPACE)
    private val run = Episodes.Task(RUN_TASK, "The whole Fight Cave, wave 1 through TzTok-Jad (63), in a cave of the player's own, in the " +
        "2009 ranged kit (rune crossbow and diamond bolts (e), black d'hide, a ranging potion, nine Saradomin brews, eighteen super restores; 99 " +
        "combat stats and Prayer), its supplies carried through every wave: Tz-Kih drains prayer, Tz-Kek splits in two, Tok-Xil ranges, " +
        "Yt-MejKot heals, Ket-Zek casts. env_reset's `wave` starts it at a later wave. Won when Jad dies; each wave cleared pays $WAVE_PAY of a " +
        "kill. The space is `$SPACE`.",
        CAVE_ANCHOR, 16, 20000, mapOf("fightCaves" to mapOf("wave" to 1, "kit" to "ranged")),
        success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = SPACE)
    val tasks = listOf(jad, late, run, corp)

    /** [fixture] of a Fight Cave task with env_reset's `wave` (1-63) in place of the task's own start, and the player's
     *  loadout ([kit]: env_reset's kits) in place of its own kit. */
    fun fixture(task: Episodes.Task, fixture: Map<String, Any?>, params: Map<String, Any?>, kit: Duel.Build? = null): Map<String, Any?> {
        val fc = fixture["fightCaves"] as? Map<*, *> ?: return fixture
        return if (!owns(task)) fixture else fixture + mapOf("fightCaves" to fc + listOfNotNull((params["wave"] as? Int)?.let { "wave" to it }, kit?.let { "kit" to it }))
    }
    /** Whether [task]'s player may bring a loadout: the Fight Cave's. */
    fun takesKits(task: Episodes.Task) = owns(task) && task !== corp

    fun owns(task: Episodes.Task) = task.space == SPACE

    // ---- the space ----

    class Entry(val name: String, val columns: List<String>, val doc: String) { val n get() = columns.size }

    private val SLOT_COLS = listOf("present") + KINDS.map { it.first } + listOf("hitpoints", "dx", "dy", "distance", "attacking_you", "distracted")
    val OBS = listOf(
        Entry("self", listOf("hitpoints", "prayer", "protect_melee", "protect_missiles", "protect_magic", "boost_on", "food", "brew_doses",
            "restore_doses", "boost_doses", "special", "frozen_ticks", "dx", "dy", "attacking", "barrages", "ranged", "magic", "defence"),
            "the player: hitpoints / 99, prayer / 99, its overheads and boost prayer on, sharks / 20, brew doses / 40, restore and prayer " +
                "doses / 80, ranging or super attack and strength doses / 16, special / 100, ticks frozen / 16, where it stands from its fight's middle / 32 " +
                "(a Fight Cave copy's own middle, where a run starts; the lair's anchor), attacking, blood barrages its runes pay for / 100, its ranged, magic and defence levels now / 99"),
        Entry("npcs", (1..SLOTS).flatMap { i -> SLOT_COLS.map { "npc${i}_$it" } },
            "$SLOTS NPC slots, the goal first, then healers, then the strongest, the nearer first among one kind: present, the kind one-hot " +
                "(${KINDS.joinToString { it.first }}), its hitpoints / its max, dx and dy from the player / 16, the distance / 16, whether it " +
                "fights the player, a healer's distraction (1: hit by the player, it fights instead of healing). The attack head's k names slot k."),
        Entry("telegraph", listOf("jad_ranged", "jad_magic", "jad_melee", "ticks_to_land", "jad_next_attack", "jad_present"),
            "TzTok-Jad's swing on its way (its style one-hot, from the swing's animation: 9276 ranged, 9300 magic, 9277 melee) and the ticks to " +
                "its landing / 8 (the overhead is read as it lands: ${TzhaarFightCaveNPC.JAD_HIT_DELAY} after the animation for ranged and magic, " +
                "1 for melee), the ticks to his next swing / 8, whether he is up"),
        Entry("healers", listOf("alive", "healing"), "Jad's Yt-HurKot: those alive / 4, those healing him (not yet hit by the player) / 4"),
        Entry("corp", listOf("corp_present", "corp_hitpoints", "corp_next_attack", "under_corp", "core_present", "core_jumping", "core_dx", "core_dy", "core_adjacent"),
            "the Corporeal Beast: up, hitpoints / 2000, ticks to his next swing / 8, the player under him (his stomp's); his dark energy core: " +
                "up, in the air (it cannot be hit then), dx and dy from the player / 16, beside the player (it leeches then)"),
        Entry("splash", (1..SPLASHES).flatMap { i -> listOf("active", "dx", "dy", "ticks_to_land", "on_you").map { "tile${i}_$it" } },
            "the beast's splash: the tiles still to land (the first, then the four copies thrown off it), each dx and dy from the player / 8, " +
                "the ticks to its landing / 4, the player on it"),
        // wave_ticks (caves-fast-4) last: a net from before it is widened by name with its weights at zero (rs_rl.ego.widen)
        Entry("fight", listOf("wave", "monsters_left", "progress", "goal_hitpoints", "wave_ticks"),
            "the Fight Cave's wave / 63, its monsters left / 8, ticks into the episode / its budget, the goal's (Jad's, the beast's) hitpoints / its max, " +
                "ticks since the wave began (the episode's start, else the step its last wave was cleared) / $WAVE_CLOCK, at most 1"),
        Entry("events", listOf("damage_dealt", "damage_taken", "step_ticks", "kills", "ate", "drank"),
            "the step's damage to the goal / 50, damage taken / 50, ticks / 8, kills, sharks eaten, doses drunk"),
        // the last entry: a net from before it is widened with its columns' weights at zero (rs_rl.ego.widen)
        Entry("terrain", Terrain.COLUMNS, "the ground around the player against the monster it attacks, else the nearest (Terrain): " + Terrain.DOC),
        Entry(LoadoutHeads.ENTRY, LoadoutHeads.COLUMNS, LoadoutHeads.DOC), Entry(BuildView.ENTRY, BuildView.COLUMNS, BuildView.DOC))
    val PRIVILEGED = Entry("privileged", listOf("goal_hitpoints_exact", "hitpoints_exact"), "for a critic only: the goal's hitpoints and the player's, exact / 1000")
    /** The space's own heads, the tile head last of them, then the special bar and the loadout heads: a net from before any of
     *  them reads the heads before it as they were. */
    val HEADS: Map<String, Int> = linkedMapOf("attack" to 1 + 2 * SLOTS, "prayer" to 5, "boost" to 3, "consume" to 5, "move" to 9, "tile" to Terrain.HEAD, "special" to 2) + LoadoutHeads.HEADS
    val sizes: Pair<Int, Int> = (OBS.sumOf { it.n } + PRIVILEGED.n) to HEADS.values.sum()

    fun contract(): Map<String, Any?> = linkedMapOf(
        "observation" to OBS.map { linkedMapOf("name" to it.name, "shape" to listOf(it.n), "id_columns" to emptyList<Int>(), "partial" to true, "doc" to it.doc, "columns" to it.columns) },
        "privileged" to listOf(linkedMapOf("name" to PRIVILEGED.name, "shape" to listOf(PRIVILEGED.n), "doc" to PRIVILEGED.doc)),
        "actions" to linkedMapOf("heads" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "n" to n) },
            "doc" to "act is one integer per head, every head read each step, applied in the order consume, prayer, boost, move, attack. " +
                "attack k (1-$SLOTS): attack slot k's NPC with the weapon worn (a no-op while already attacking it); ${SLOTS + 1}-${2 * SLOTS}: blood " +
                "barrage at slot k - $SLOTS's NPC (open on the Ancient book with 92 Magic, the runes, and the NPC within 10 tiles). prayer 1-3: protect " +
                "from melee, missiles, magic on; 4: every overhead off. boost 1: the kit's boost prayer on (Eagle Eye with a crossbow, Piety otherwise), " +
                "2: off. consume 1: a shark, 2: a Saradomin brew dose, 3: a super restore (or prayer potion) dose, 4: a ranging (or super strength, then " +
                "attack) dose; one a step, as the game's eat and drink clocks allow. move k (1-8): a walk to two tiles north, north-east, east, " +
                "south-east, south, south-west, west, north-west; masked while frozen; a step breaks off an attack. tile 1-8 (R30): a step " +
                "to the tile next to the player toward north, north-east, east, south-east, south, south-west, west, north-west (open where " +
                "the step is, when env_reset's tiles asks for the head; shut otherwise), taken as a move is when move is 0, and like one it " +
                "breaks an attack off; the terrain entry shows the ground. special 1: the weapon's special bar on, with the energy; a granite " +
                "maul's, Excalibur's and their like go out on the click. " + LoadoutHeads.HEADS_DOC + ". It shuts consume and attack ${SLOTS + 1}-${2 * SLOTS}, which these heads do."),
        "masks" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "shape" to listOf(n)) })

    // ---- a fight ----

    /** One episode's fight: its goal, what was counted at its last step, and its slots' NPCs. */
    class Fight(val task: Episodes.Task) {
        var slots: List<NPC> = emptyList()
        var goal: NPC? = null
        /** The goal's lowest hitpoints yet: damage pays only below it, so a heal (a healer's, the core's) and its
         *  re-damage pay nothing twice. */
        var goalHp = 0
        var goalMax = 1
        var wave = 0
        var food = 0
        var doses = 0
        var dealt = 0; var taken = 0; var kills = 0; var waves = 0; var ate = 0; var drank = 0
        /** The episode's ticks when its wave began: its start, else the last step a wave was cleared (fight's wave_ticks). */
        var waveAt = 0
        /** Jad's swings landed and those the right overhead met (TzhaarFightCaveNPC.MET), and the tick of the last counted. */
        var swings = 0; var met = 0; var metAt = -1
        /** env_reset's tiles: the tile head open */
        var tiles = false
        /** the player's loadout (env_reset's kits), null in the task's own kit; what the loadout and build entries read either way */
        var kit: LoadoutHeads.Kit? = null
        var shown: LoadoutHeads.Kit? = null
    }

    private val fights = java.util.WeakHashMap<Episodes.Episode, Fight>()
    fun fight(e: Episodes.Episode): Fight? = fights[e]

    /** A death in one of these fights (game thread, from the zones' death hooks): caught, the episode's end; true when caught.
     *  An ended episode's player still has its deaths caught until its next episode begins (a shared world's restart waits
     *  for its null act while the monsters swing on). */
    @JvmStatic
    fun intercept(e: Entity): Boolean {
        // a seat's death is the game's own (the cave puts them out, their kit kept): only a training episode's is caught
        if (e !is Player || Env.episode(e.username.lowercase().replace(' ', '_'))?.takeIf { !it.seat }?.task?.let { owns(it) } != true) return false
        if (!dead(e)) e.setAttribute(DEAD, GameWorld.ticks)
        e.properties.combatPulse.stop(); e.pulseManager.clear()
        for (n in RegionManager.getLocalNPCs(e.location, 20)) if (n.properties.combatPulse.getVictim() === e) n.properties.combatPulse.stop()
        return true
    }

    fun dead(p: Player) = p.getAttribute<Int?>(DEAD, null) != null

    // ---- a seat (env_seat: a player of the world in their own Fight Cave, fight()'s caves route) ----

    /** The cave's entrance in the TzHaar city (TzhaarListeners: its Enter starts a run at the fight_caves_wave dial's wave). */
    private const val ENTRANCE = 9356

    /** Whether env_seat's `where` names the Fight Cave (its target in fight(): "Fight Cave", "TzTok-Jad"). */
    fun named(where: String) = listOf("fight cave", "jad", "caves").any { it in where.lowercase() }

    /** env_seat's `where` for the Fight Cave (game thread): its entrance as the door to click, its tile to walk to, and
     *  whether [p] fights in a cave of their own now. */
    fun where(p: Player?): Map<String, Any?> {
        val door = (-8..8).asSequence().flatMap { dx -> (-8..8).asSequence().map { dy -> RegionManager.getObject(CAVE_ANCHOR.transform(dx, dy, 0)) } }
            .firstOrNull { it != null && it.id == ENTRANCE }
        val at = door?.location ?: CAVE_ANCHOR
        return mapOf("general" to "fight_cave", "x" to at.x, "y" to at.y, "z" to at.z, "inside" to (p != null && cave(p) != null),
            "door" to door?.let { d -> mapOf("name" to d.name, "option" to d.definition.options.firstOrNull { it != null }, "x" to d.location.x, "y" to d.location.y, "z" to d.location.z) })
    }

    /** Why [p] cannot be seated in [task] where they stand (game thread), or null: a seat is a Fight Cave task's, in a cave
     *  of the player's own, behind a protection prayer as the policy fights. */
    fun refusal(p: Player, task: Episodes.Task): String? = when {
        task === corp -> "a seat fights the Fight Cave ($JAD_TASK, $LATE_TASK, $RUN_TASK), not the Corporeal Beast"
        cave(p) == null -> "stand in a Fight Cave of your own first (the cave entrance in the TzHaar city)"
        p.skills.getStaticLevel(Skills.PRAYER) < PrayerType.PROTECT_FROM_MISSILES.level -> "your Prayer is below 40: no protection from missiles, and the policy fights behind it"
        else -> null
    }

    private fun alive(n: NPC?) = n != null && n.isActive && !DeathTask.isDead(n) && n.skills.lifepoints > 0 && n.respawnTick <= GameWorld.ticks
    private fun cave(p: Player): TzhaarFightCavesPlugin? = p.getAttribute<TzhaarFightCavesPlugin?>(TzhaarFightCavesPlugin.CAVE, null)
    /** The lair's beast: the controller's, or (an area reset made him anew before he entered its zone) the one standing in it. */
    private fun corpBeast(): NPC? = CorpAreaController.corpBeast?.takeIf { it.isActive }
        ?: core.game.world.repository.Repository.npcs.firstOrNull { it.id == CORP && it.isActive && CorpAreaController.borders.insideBorder(it.location) }
    private fun core(): NPC? = (corpBeast()?.behavior as? CorporealBeastNPC)?.darkEnergyCore?.takeIf { it.isActive && !DeathTask.isDead(it) }
    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))
    private fun b(v: Boolean) = if (v) 1.0 else 0.0
    /** Doses in [ids], potions listed four doses to one in turn. */
    private fun doses(p: Player, ids: List<Int>) = ids.withIndex().sumOf { (i, id) -> p.inventory.getAmount(id) * (4 - i % 4) }
    private fun sharks(p: Player) = p.inventory.getAmount(SHARKS[0])

    /** The food it carries: its sharks, or its loadout's food and karambwans. */
    private fun foods(p: Player, f: Fight) = f.kit?.let { LoadoutHeads.foods(p, it) } ?: sharks(p)

    /** The NPCs of [p]'s fight now, in slot order. */
    private fun npcs(f: Fight, p: Player): List<NPC> {
        val all = if (f.task === corp) listOfNotNull(corpBeast()?.takeIf { alive(it) }, core())
            else cave(p)?.activeNPCs?.filter { alive(it) } ?: emptyList()
        return all.sortedWith(compareBy({ kind(it) }, { cheb(it.location, p.location) })).take(SLOTS)
    }

    /** The goal: Jad once he is up (the Fight Cave), the beast (his lair). */
    private fun goal(f: Fight, p: Player): NPC? = if (f.task === corp) corpBeast() else f.goal ?: cave(p)?.activeNPCs?.firstOrNull { it.id == JAD }

    /** An episode's first observation (game thread): the fight's counters from where the player stands now. */
    fun begin(e: Episodes.Episode, p: Player, stepTicks: Int = 0): Map<String, Any?> {
        p.removeAttribute(DEAD); p.removeAttribute(DRAINED)
        if (e.task === corp) corpBeast()?.let { c -> // the lair is the real one: its beast starts each episode whole
            c.properties.combatPulse.stop(); c.skills.lifepoints = c.skills.maximumLifepoints; c.removeAttribute(CorporealBeastNPC.SPLASH)
            (c.behavior as? CorporealBeastNPC)?.let { b -> b.darkEnergyCore?.clear(); b.darkEnergyCore = null; b.forceCoreRoll = false }
        }
        val f = Fight(e.task)
        fights[e] = f
        f.tiles = e.params["tiles"] == true
        f.kit = e.kit?.let { LoadoutHeads.Kit(it) }
        LoadoutHeads.begin(e, p)
        f.shown = f.kit ?: LoadoutHeads.own(p, boostPrayer(p), steady = true)
        f.food = foods(p, f); f.doses = doses(p, BREWS + RESTORES + BOOSTS)
        f.wave = p.getAttribute("fc_wave", 0)
        look(f, p)
        return arrays(e, f, p, DoubleArray(OBS.first { it.name == "events" }.n), stepTicks)
    }

    private fun look(f: Fight, p: Player) {
        f.slots = npcs(f, p)
        val g = goal(f, p)
        if (g != null && g !== f.goal) { f.goal = g; f.goalHp = g.skills.lifepoints; f.goalMax = max(1, g.skills.maximumLifepoints) }
    }

    private fun castable(p: Player, n: NPC): Boolean {
        if (p.spellBookManager.spellBook != SpellBookManager.SpellBook.ANCIENT.interfaceId || p.skills.getLevel(Skills.MAGIC) < 92) return false
        if (barrages(p) < 1 || cheb(p.location, n.location) > 10) return false
        return p.getAttribute("magic-delay", 0) <= GameWorld.ticks
    }

    private fun barrages(p: Player): Int {
        val spell = SpellBookManager.SpellBook.ANCIENT.getSpell(BARRAGE) as? core.game.node.entity.combat.spell.CombatSpell ?: return 0
        return spell.castRunes.minOfOrNull { p.inventory.getAmount(it.id) / it.amount } ?: 0
    }

    private fun boostPrayer(p: Player): PrayerType =
        if (p.equipment[3]?.name?.contains("bow", true) == true) PrayerType.EAGLE_EYE else PrayerType.PIETY

    private fun unlocked(p: Player, t: PrayerType) = p.skills.getStaticLevel(Skills.PRAYER) >= t.level &&
        (t != PrayerType.PIETY || content.quest.kingsransom.KnightWaves.done(p))

    fun masks(p: Player, f: Fight): Map<String, List<Int>> {
        val dead = dead(p)
        val k = f.kit
        val drinks = k == null && Duel.canDrink(p) // a loadout's food, potions and spells have heads of their own
        fun open(v: Boolean) = if (v && !dead) 1 else 0
        val attack = listOf(1) + (0 until SLOTS).map { open(f.slots.getOrNull(it)?.let { n -> alive(n) && !n.isInvisible } == true) } +
            (0 until SLOTS).map { open(k == null && f.slots.getOrNull(it)?.let { n -> alive(n) && !n.isInvisible && castable(p, n) } == true) }
        val points = p.skills.prayerPoints > 0
        val prayer = listOf(1) + OVERHEADS.map { open(points && unlocked(p, if (k == null) it else content.skill.prayer.AncientCurses.inOpenBook(p, it))) } + 1
        val boost = listOf(1, open(points && (if (k == null) unlocked(p, boostPrayer(p)) else (0..2).any { LoadoutHeads.boost(p, k, it).first })), 1)
        val consume = listOf(1, open(k == null && Duel.canEat(p) && sharks(p) > 0), open(drinks && doses(p, BREWS) > 0),
            open(drinks && doses(p, RESTORES) > 0), open(drinks && doses(p, BOOSTS) > 0))
        val move = listOf(1) + DIRS.map { open(Duel.frozen(p) == 0) }
        return linkedMapOf("attack" to attack, "prayer" to prayer, "boost" to boost, "consume" to consume, "move" to move,
            "tile" to Terrain.masks(p.location, !dead && f.tiles && Duel.frozen(p) == 0), "special" to listOf(1, open(k != null && LoadoutHeads.specials(p)))) +
            LoadoutHeads.masks(p, k, dead, attack.subList(1, 1 + SLOTS).any { it == 1 })
    }

    /** Applies [act] (one integer per head; game thread). Returns what it did. */
    fun act(a: Agent, p: Player, e: Episodes.Episode, act: List<Int>): String {
        if (dead(p)) return "dead"
        val f = fights[e] ?: return "no fight" // its slots as the observation the act was chosen on listed them
        val h = HEADS.keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        val did = ArrayList<String>()
        val kit = f.kit
        if (kit == null) when (head("consume")) {
            1 -> if (Duel.click(a, p, SHARKS, "Eat")) did.add("eat")
            2 -> if (Duel.click(a, p, BREWS, "Drink")) did.add("brew")
            3 -> if (Duel.click(a, p, RESTORES, "Drink")) did.add("restore")
            4 -> if (Duel.click(a, p, BOOSTS, "Drink")) did.add("boost potion")
        }
        // a loadout's gear, food and potions; a click of theirs takes the attack off: its own click goes in behind them
        val was = p.properties.combatPulse.let { if (it.isAttacking) it.getVictim() as? NPC else null }
        val clicked = kit != null && LoadoutHeads.outfit(a, p, kit, ::head, did)
        when (val pr = head("prayer")) {
            // the policy's standard-book choice as the player's open book has it (a Deflect on the curses)
            in 1..3 -> content.skill.prayer.AncientCurses.inOpenBook(p, OVERHEADS[pr - 1]).let { if (!p.prayer.get(it) && p.skills.prayerPoints > 0 && unlocked(p, it)) p.prayer.toggle(it); did.add("pray ${it.name.lowercase()}") }
            4 -> { OVERHEADS.map { content.skill.prayer.AncientCurses.inOpenBook(p, it) }.filter { p.prayer.get(it) }.forEach { p.prayer.toggle(it) }; did.add("overheads off") }
        }
        val bp = content.skill.prayer.AncientCurses.inOpenBook(p, boostPrayer(p)) // Turmoil or a leech on the curses
        if (kit != null) {
            val style = LoadoutHeads.styleOf(p, kit, ::head)
            when (head("boost")) { 1 -> LoadoutHeads.pray(p, kit, style, true); 2 -> (0..2).forEach { LoadoutHeads.pray(p, kit, it, false) } }
            LoadoutHeads.extras(a, p, kit, ::head, did)
        } else when (head("boost")) {
            1 -> if (!p.prayer.get(bp) && p.skills.prayerPoints > 0 && unlocked(p, bp)) { p.prayer.toggle(bp); did.add("boost") }
            2 -> if (p.prayer.get(bp)) { p.prayer.toggle(bp); did.add("boost off") }
        }
        val m = head("move")
        if (m in 1..DIRS.size && Duel.frozen(p) == 0) {
            val (dx, dy) = DIRS[m - 1]
            a.send(Packet.WorldspaceWalk(p, p.location.x + dx, p.location.y + dy, false))
            did.add("move $m")
            return did.joinToString(", ") // the step breaks an attack off
        }
        val to = if (f.tiles && Duel.frozen(p) == 0) Terrain.tile(p.location, head("tile")) else null
        if (to != null) {
            a.send(Packet.WorldspaceWalk(p, to.x, to.y, false))
            did.add("tile ${head("tile")}")
            return did.joinToString(", ") // as a move, it breaks an attack off
        }
        val k = head("attack")
        if (kit != null) {
            val n = if (k !in 1..SLOTS) null else f.slots.getOrNull(k - 1)?.takeIf { alive(it) }
            if (LoadoutHeads.cast(a, p, kit, head("cast"), n, did)) return did.joinToString(", ")
            if (clicked) { (n ?: was)?.let { a.send(core.net.packet.`in`.Packet.PlayerAttack(p, it)) }; return did.joinToString(", ") }
        }
        if (k in 1..(if (kit == null) 2 * SLOTS else SLOTS)) {
            val n = f.slots.getOrNull((k - 1) % SLOTS)?.takeIf { alive(it) && !it.isInvisible }
            if (n != null && k > SLOTS) {
                if (castable(p, n)) { a.send(Packet.ComponentNpcAction(p, SpellBookManager.SpellBook.ANCIENT.interfaceId, BARRAGE, n.index)); did.add("barrage ${k - SLOTS}") }
            } else if (n != null) {
                val pc = p.properties.combatPulse
                if (!(pc.isAttacking && pc.getVictim() === n)) p.attack(n)
                did.add("attack $k")
            }
        }
        return if (did.isEmpty()) "noop" else did.joinToString(", ")
    }

    /** A step's result (game thread): what the step paid, the next observation. */
    fun settle(e: Episodes.Episode, p: Player?, stepTicks: Int, did: String, taken: Int, kinds: List<String>): Map<String, Any?> {
        val f = fights[e]!!
        e.steps++; e.ticks += stepTicks
        val info = linkedMapOf<String, Any?>("did" to did, "steps" to e.steps, "ticks" to e.ticks, "events" to kinds)
        if (p == null) { e.done = true; return linkedMapOf("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to true, "truncated" to false, "info" to info + mapOf("offline" to true, "success" to false, "return" to e.returned)) }
        look(f, p)
        // the goal's fall below its lowest yet over the step
        val g = f.goal
        val now = if (alive(g)) g!!.skills.lifepoints else if (g != null) 0 else f.goalHp
        val dealt = max(0, f.goalHp - now)
        f.goalHp = min(f.goalHp, now)
        val killed = g != null && !alive(g) && !dead(p)
        val wave = p.getAttribute("fc_wave", f.wave)
        val cleared = if (f.task === corp) 0 else max(0, min(wave, 62) - f.wave)
        f.wave = max(f.wave, wave)
        val kills = kinds.count { it == "kill" }
        // a Jad swing landed this step: met by the right overhead or not (info.shape.protected: +-1 a swing, rs_rl.boss's dense term)
        var protected = 0.0
        g?.takeIf { it.id == JAD }?.getAttribute<IntArray?>(TzhaarFightCaveNPC.MET, null)?.takeIf { it[0] > f.metAt }?.let { m ->
            f.metAt = m[0]; f.swings++; f.met += m[1]; protected = if (m[1] == 1) 1.0 else -1.0
        }
        val food = foods(p, f); val doses = doses(p, BREWS + RESTORES + BOOSTS)
        val ate = max(0, f.food - food); val drank = max(0, f.doses - doses)
        f.food = food; f.doses = doses
        f.dealt += dealt; f.taken += taken; f.kills += kills; f.waves += cleared; f.ate += ate; f.drank += drank
        if (cleared > 0) f.waveAt = e.ticks
        val died = dead(p) || "died" in kinds
        // out of the cave (or the lair) by a way that is not the win: an exit, the game's own death in it
        val gone = !killed && if (f.task === corp) !CorpAreaController.borders.insideBorder(p.location) else cave(p) == null
        val parts = linkedMapOf("kill" to if (killed) Boss.KILL else 0.0, "waves" to WAVE_PAY * Boss.KILL * cleared,
            "damage" to Boss.DAMAGE * dealt / f.goalMax, "taken" to -Boss.DAMAGE * taken / 99.0, "death" to if (died) Boss.DEATH else 0.0,
            "supplies" to Boss.SUPPLY * (ate + drank), "time" to Boss.TIME * stepTicks)
        val r = parts.values.sum()
        val terminated = killed || died || gone
        val truncated = !terminated && e.ticks >= e.task.budget
        e.done = terminated || truncated
        e.returned += r
        info["success"] = killed; info["return"] = e.returned; info["parts"] = parts; info["dealt"] = dealt; info["taken"] = taken
        info["shape"] = mapOf("protected" to protected)
        if (gone) info["left_fight"] = true
        // why it ended, in its record: a seat's answer said only "timeout" for a run that left its cave
        if (e.done) info["fight"] = record(e, f, p, killed, died, truncated) + ("ended" to when {
            killed -> if (f.task === corp) "the beast killed" else "TzTok-Jad killed"
            died -> "death"
            gone -> if (f.task === corp) "left the lair" else "left the cave"
            else -> "the run's budget"
        })
        val ev = doubleArrayOf(dealt / 50.0, taken / 50.0, stepTicks / 8.0, kills.toDouble(), ate.toDouble(), drank.toDouble())
        return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays(e, f, p, ev, stepTicks) +
            linkedMapOf("reward" to r, "terminated" to terminated, "truncated" to truncated, "info" to info)
    }

    private fun record(e: Episodes.Episode, f: Fight, p: Player?, killed: Boolean, died: Boolean, timeout: Boolean): Map<String, Any?> =
        linkedMapOf("killed" to killed, "died" to died, "timeout" to timeout, "ticks" to e.ticks, "wave" to f.wave + 1,
            "waves_cleared" to f.waves, "goal_left" to goalNow(f).toDouble() / f.goalMax, "dealt_goal" to f.dealt, "taken" to f.taken,
            "kills" to f.kills, "food_used" to f.ate, "doses_used" to f.drank, "hitpoints_left" to p?.skills?.lifepoints,
            "jad_swings" to f.swings, "jad_met" to f.met, "prayer_drained" to (p?.getAttribute(DRAINED, 0.0) ?: 0.0))

    /** [e]'s fight so far, in settle's info.fight terms (a seat ended before its fight was: `end`, the player taking over). */
    fun summary(e: Episodes.Episode, p: Player?): Map<String, Any?> =
        fights[e]?.let { record(e, it, p, killed = false, died = false, timeout = true) } ?: emptyMap()

    private fun goalNow(f: Fight) = f.goal?.let { if (alive(it)) it.skills.lifepoints else 0 } ?: 0

    private fun arrays(e: Episodes.Episode, f: Fight, p: Player, ev: DoubleArray, stepTicks: Int): Map<String, Any?> {
        val t = GameWorld.ticks
        val at = p.location
        // a cave copy's own middle (the copy's corner + BossStage's start), not the task's anchor: that is the real cave's
        // entrance, and a copy's distance from it changes with every copy the world makes
        val origin = cave(p)?.base?.transform(platform.agent.BossStage.CAVE_X, platform.agent.BossStage.CAVE_Y, 0) ?: e.anchor
        val self = listOf(p.skills.lifepoints / 99.0, p.skills.prayerPoints / 99.0) + OVERHEADS.map { b(p.prayer.get(it)) } + b(f.kit?.let { LoadoutHeads.boosting(p, it) } ?: p.prayer.get(boostPrayer(p))) +
            listOf(foods(p, f) / 20.0, doses(p, BREWS) / 40.0, doses(p, RESTORES) / 80.0, doses(p, BOOSTS) / 16.0, p.settings.specialEnergy / 100.0,
                Duel.frozen(p) / 16.0, (at.x - origin.x) / 32.0, (at.y - origin.y) / 32.0, b(p.properties.combatPulse.isAttacking),
                min(f.kit?.let { LoadoutHeads.barrages(p, it) } ?: barrages(p), 100) / 100.0, p.skills.getLevel(Skills.RANGE) / 99.0, p.skills.getLevel(Skills.MAGIC) / 99.0, p.skills.getLevel(Skills.DEFENCE) / 99.0)
        val npcs = (0 until SLOTS).flatMap { i ->
            val n = f.slots.getOrNull(i)?.takeIf { alive(it) }
            if (n == null) List(SLOT_COLS.size) { 0.0 } else {
                val k = kind(n)
                listOf(1.0) + KINDS.indices.map { b(it == k) } + listOf(n.skills.lifepoints.toDouble() / max(1, n.skills.maximumLifepoints),
                    (n.location.x - at.x) / 16.0, (n.location.y - at.y) / 16.0, cheb(n.location, at) / 16.0,
                    b(n.properties.combatPulse.getVictim() === p), b(n is TzhaarFightCaveNPC && n.id == HEALER && n.distracted()))
            }
        }
        val jad = cave(p)?.activeNPCs?.firstOrNull { it.id == JAD && alive(it) }
        val swing = jad?.getAttribute<IntArray?>(TzhaarFightCaveNPC.SWING, null)?.takeIf { it[2] >= t }
        val telegraph = listOf(b(swing?.get(1) == CombatStyle.RANGE.ordinal), b(swing?.get(1) == CombatStyle.MAGIC.ordinal), b(swing?.get(1) == CombatStyle.MELEE.ordinal),
            (swing?.let { it[2] - t } ?: 0) / 8.0, (jad?.let { max(0, it.properties.combatPulse.getNextAttack() - t) } ?: 0) / 8.0, b(jad != null))
        val healers = cave(p)?.activeNPCs?.filter { it.id == HEALER && alive(it) } ?: emptyList()
        val healerCols = listOf(healers.size / 4.0, healers.count { !(it as TzhaarFightCaveNPC).distracted() } / 4.0)
        val c = if (f.task === corp) corpBeast()?.takeIf { alive(it) } else null
        val core = if (c != null) core() else null
        val corpCols = listOf(b(c != null), (c?.skills?.lifepoints ?: 0) / 2000.0, (c?.let { max(0, it.properties.combatPulse.getNextAttack() - t) } ?: 0) / 8.0,
            b(c != null && at.x >= c.location.x && at.y >= c.location.y && at.x < c.location.x + c.size() && at.y < c.location.y + c.size()),
            b(core != null), b(core?.isInvisible == true), ((core?.location?.x ?: at.x) - at.x) / 16.0, ((core?.location?.y ?: at.y) - at.y) / 16.0,
            b(core != null && cheb(core.location, at) <= 1))
        val tiles = (c?.getAttribute<List<IntArray>?>(CorporealBeastNPC.SPLASH, null) ?: emptyList()).filter { it[3] >= t }.take(SPLASHES)
        val splash = (0 until SPLASHES).flatMap { i -> tiles.getOrNull(i)?.let { s ->
            listOf(1.0, (s[0] - at.x) / 8.0, (s[1] - at.y) / 8.0, (s[3] - t) / 4.0, b(s[0] == at.x && s[1] == at.y)) } ?: List(5) { 0.0 } }
        val fight = listOf((f.wave + 1) / 63.0, (cave(p)?.activeNPCs?.size ?: 0) / 8.0, e.ticks.toDouble() / e.task.budget, goalNow(f).toDouble() / f.goalMax,
            min(1.0, (e.ticks - f.waveAt).toDouble() / WAVE_CLOCK))
        // the ground against the monster the player attacks, else the nearest in its slots (the first among equals)
        val foe = (p.properties.combatPulse.getVictim() as? NPC)?.takeIf { alive(it) && it in f.slots }
            ?: f.slots.filter { alive(it) }.minByOrNull { cheb(it.location, at) }
        val terrain = Terrain.view(at, foe?.let { it.location to it.size() }, f.kit?.let { LoadoutHeads.range(p, it) } ?: if (boostPrayer(p) == PrayerType.EAGLE_EYE) 7 else 0)
        val obs = linkedMapOf("self" to self, "npcs" to npcs, "telegraph" to telegraph, "healers" to healerCols, "corp" to corpCols, "splash" to splash,
            "fight" to fight, "events" to ev.toList(), "terrain" to terrain,
            LoadoutHeads.ENTRY to LoadoutHeads.view(p, f.shown!!), BuildView.ENTRY to LoadoutHeads.build(p, f.shown!!, foe))
        return linkedMapOf("obs" to obs, "mask" to masks(p, f), "privileged" to listOf(goalNow(f) / 1000.0, p.skills.lifepoints / 1000.0))
    }
}

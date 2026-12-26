package content.minigame.dungeoneering

import core.cache.def.impl.NPCDefinition
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.npc.AbstractNPC
import core.game.world.map.Location
import kotlin.random.Random

/**
 * A monster of a floor: counted toward the end screen's level mod, and its room's guardians while alive. A boss fights
 * as its [fight] has it (Bosses.kt).
 */
class DungeonMonster(id: Int, location: Location?, val dungeon: Dungeon? = null, val room: Int = -1, val boss: Boolean = false) : AbstractNPC(id, location) {
    var fight: BossFight? = null
    /** Called up by a boss with no end to them: it drops nothing and counts for nothing. */
    var summoned = false
    /** The shadow silk hood does not hide from it. */
    var seesHidden = false

    override fun construct(id: Int, location: Location, vararg objects: Any): AbstractNPC = DungeonMonster(id, location)
    override fun getIds(): IntArray = intArrayOf()

    override fun init() {
        super.init()
        isRespawn = false
        // 2010: a floor's monsters attack whoever comes near, whatever their level, with no tolerance; set
        // after init, so the handler too, as init built none for a definition the config calls unaggressive
        setAggressive(true)
        aggressiveHandler = core.game.node.entity.npc.agg.AggressiveHandler(this, object : core.game.node.entity.npc.agg.AggressiveBehavior() {
            override fun ignoreCombatLevelDifference() = true
            // the engine picks whom to attack here, not by the monster's own rule: a thrower beside a door hit the next room
            override fun canSelectTarget(entity: Entity, target: Entity) = this@DungeonMonster.canSelectTarget(target) && super.canSelectTarget(entity, target)
        }).also { it.isAllowTolerance = false; it.radius = 5 }
        isWalks = true
        setWalkRadius(5)
        fight?.spawned()
    }

    // Stomp's model includes the portal behind it. Turning towards a fighter shows
    // the back of the portal and hides the boss. An eye of World-gorger's is set in its wall.
    override fun face(entity: Entity?): Boolean = if ((fight is Stomp || fight is FamishedEye) && entity != null) false else super.face(entity)

    override fun getSwingHandler(swing: Boolean): CombatSwingHandler =
        if (swing && SlayerUniques.uncloaks(this, properties.combatPulse.getVictim())) SlayerUniques.Uncloak // the shadow silk hood's wearer
        else fight?.handler ?: dragon(swing) ?: super.getSwingHandler(swing)

    private val isDragon: Boolean get() = DungeonDragons.isDragon(name)
    private var reach: CombatSwingHandler? = null
    /** A dragon's swings (DungeonDragons), new for each [swing]; one kept to be asked, every tick, what it reaches. */
    private fun dragon(swing: Boolean): CombatSwingHandler? = when {
        !isDragon -> null
        swing -> DungeonDragons.handler(name)
        else -> reach ?: DungeonDragons.handler(name).also { reach = it }
    }
    // as the surface's dragons: no dragon burns
    override fun getDragonfireProtection(fire: Boolean): Int = if (isDragon) 0x2 or 0x4 or 0x8 else super.getDragonfireProtection(fire)
    /** A forgotten warrior's, which his swing and its sound follow; null for any other kind. */
    private val weapon: ForgottenWeapon? get() = ForgottenWeapon.of(id)
    override fun getAudio(index: Int): core.game.node.entity.player.link.audio.Audio? =
        if (MonsterSounds.voiced(when (index) { 0 -> properties.attackAnimation; 1 -> properties.defenceAnimation; else -> properties.deathAnimation })) null
        else weapon?.sound?.takeIf { index == 0 }?.let { core.game.node.entity.player.link.audio.Audio(it) } ?: MonsterSounds.audio(name, index) ?: super.getAudio(index)
    /** Asked as the swing's animation has just started: a boss's special has sounds its plain swing may lack. */
    override fun getAttackAudio(style: core.game.node.entity.combat.CombatStyle?): core.game.node.entity.player.link.audio.Audio? =
        if (MonsterSounds.voiced(animator.animation)) null
        else if (weapon != null) getAudio(0)
        else if (MonsterSounds.BY_NAME.containsKey(name?.trim())) MonsterSounds.attack(name, style) else super.getAttackAudio(style)

    override fun initConfig() {
        super.initConfig()
        Monsters.attackTicks(name)?.let { properties.attackSpeed = it }
        weapon?.animation?.let { properties.attackAnimation = it }
        // a dragon casts at its Attack level (npc_configs), but its hide stops magic no better than before it cast (ours: no page tells)
        if (isDragon) setAttribute("academy:magic_defence_level", 1)
    }

    /**
     * A floor's monster fights only who stands in its own room, and is fought only from there: a door between two rooms
     * is a way through, not a window, and one beyond it reached a player at the door with its spells.
     */
    private fun sameRoom(e: Entity): Boolean = dungeon == null || room < 0 || dungeon.map.roomAt(e.location) == room

    /** Who has hit it: the shadow silk hood hides its wearer from a humanoid only till then. */
    private val provoked = HashSet<Entity>()

    override fun canSelectTarget(target: Entity): Boolean =
        sameRoom(target) && (seesHidden || target in provoked || !SlayerUniques.hidden(this, target)) && super.canSelectTarget(target)


    override fun handleTickActions() {
        // its victim has left its room: the fight is over
        properties.combatPulse.getVictim()?.let { if (!sameRoom(it)) properties.combatPulse.stop() }
        if (skills.lifepoints > 0 && fight?.tick() == true) return
        if (skills.lifepoints > 0 && name == "Reborn mage") raise()
        super.handleTickActions()
    }

    private val raised = ArrayList<DungeonMonster>()

    /**
     * A reborn mage raises reborn warriors as it fights (its 2011 page: "the ability to summon Reborn warriors", which
     * linger once it dies); ours: one in 15 ticks in combat, two at a time, of its own level, beside it.
     */
    private fun raise() {
        val target = properties.combatPulse.getVictim() ?: return
        raised.removeIf { !it.isActive || it.skills.lifepoints <= 0 }
        if (raised.size >= 2 || Random.nextInt(15) != 0) return
        val id = Monsters.pick("Reborn warrior", definition.combatLevel) ?: return
        val at = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1).map { (dx, dy) -> location.transform(dx * size(), dy * size(), 0) }
            .firstOrNull { core.game.world.map.RegionManager.isTeleportPermitted(it) } ?: return
        core.api.sendGraphics(Bosses.gfx(2399), at)
        raised += DungeonMonster(id, at, dungeon, room).also { it.init(); it.attack(target) }
    }

    override fun checkImpact(state: BattleState) {
        super.checkImpact(state)
        state.attacker?.let { provoked += it }
        fight?.hit(state)
        DgFamiliars.hit(this, state)
        Titles.hit(this, state)
    }

    // a Daemonheim Slayer creature is hurt only by one with its Slayer level
    override fun isAttackable(entity: Entity, style: core.game.node.entity.combat.CombatStyle?, message: Boolean): Boolean {
        if (!sameRoom(entity)) {
            if (message && entity is core.game.node.entity.player.Player) core.api.sendMessage(entity, "I can't reach that.")
            return false
        }
        val need = Monsters.slayerLevel(id)
        if (need > 0 && entity is core.game.node.entity.player.Player && entity.skills.getLevel(core.game.node.entity.skill.Skills.SLAYER) < need) {
            if (message) core.api.sendMessage(entity, "You need a Slayer level of $need to fight this monster.")
            return false
        }
        if (fight?.attackable(entity, message) == false) return false
        return super.isAttackable(entity, style, message)
    }

    override fun takes(hit: Int, state: BattleState?): Int = fight?.takes(hit, state) ?: hit
    override fun onImpact(entity: Entity, state: BattleState) { super.onImpact(entity, state); fight?.landed(entity) }

    override fun getFormattedHit(state: BattleState, hit: Int): Double =
        super.getFormattedHit(state, hit).let { fight?.formatHit(state, it) ?: it }

    /** Where it died (its drops fall there), once dead. */
    var diedAt: Location? = null; private set

    override fun commenceDeath(killer: Entity?) {
        fight?.dying()
        super.commenceDeath(killer)
    }

    override fun finalizeDeath(killer: Entity?) {
        fight?.died()
        val at = location
        diedAt = at
        val ends = boss && fight?.ends() != false
        val drops = if (ends) DungeonDrops.boss(name.trim(), definition.combatLevel) else if (boss || summoned) emptyList() else DungeonDrops.roll(name, definition.combatLevel)
        super.finalizeDeath(killer)
        val d = dungeon ?: return
        if (d.marked === this) d.mark(null)
        if (summoned) return
        d.killed++
        Titles.killed(this, killer)
        if (ends) d.bossKilled() else if (!boss) Journals.killed(d, at)
        val spot = DungeonDrops.spot(if (ends) fight?.dropsAt(at) ?: at else at, killer)
        for ((id, n) in drops) DungeonDrops.place(id, n, spot)
    }

    companion object {
        /** Whether [victim], hit by [attacker], fights back: not at a floor's monster it could not attack from where it stands, or it walks at the wall for it. */
        @JvmStatic fun foughtBack(victim: Entity, attacker: Entity?): Boolean =
            attacker !is DungeonMonster || attacker.isAttackable(victim, victim.getSwingHandler(false).type, false)
    }
}

/**
 * Who lives on a floor (the 2010 wiki's Monsters and Floor pages): the monsters of every floor and those of the floor's
 * theme. 601 gives each a definition per level step (the forgotten warrior 242 of them); we pick the step nearest a
 * room's level. How a level follows the floor and the party is in [level].
 */
object Monsters {
    // the mastyxes are Hunter's (trapped for their hides; Resources.place puts them), not a room's
    val EVERY_FLOOR = listOf("Forgotten warrior", "Forgotten ranger", "Forgotten mage", "Giant rat", "Mysterious shade")
    val THEMED = mapOf(
        Theme.FROZEN to listOf("Ice warrior", "Ice spider", "Thrower troll", "Ice giant", "Ice troll", "Ice elemental",
            "Frost dragon", "Icefiend", "Hydra"),
        // the 2011 Monsters page's Abandoned column
        Theme.ABANDONED to listOf("Animated pickaxe", "Earth warrior", "Hobgoblin", "Zombie", "Giant skeleton", "Dungeon spider",
            "Green dragon", "Skeleton", "Hill giant", "Bat", "Giant bat"),
        // its Furnished column
        Theme.FURNISHED to listOf("Guard dog", "Dungeon spider", "Brute", "Iron dragon", "Bat", "Giant bat"),
        // its Occult column
        Theme.OCCULT to listOf("Animated book", "Fire giant", "Hellhound", "Lesser demon", "Greater demon", "Necromancer", "Black demon",
            "Red dragon", "Skeleton", "Zombie", "Ghost", "Dungeon spider", "Bat", "Giant bat"),
        // its Warped column (the reborn warriors come only at a reborn mage's call)
        Theme.WARPED to listOf("Dungeon spider", "Skeleton", "Zombie", "Black dragon", "Bat", "Giant bat", "Reborn mage", "Animated book",
            "Animated pickaxe", "Guard dog", "Brute", "Lesser demon", "Greater demon", "Black demon", "Ankou"),
    )

    /** Warped's own looks of the giant rat, guard dog and brute (634's, by name): its floors take these. */
    private val WARPED_LOOKS: Map<String, List<Pair<Int, Int>>> by lazy {
        steps(Dg.ported634(12914..12951)).filterKeys { it in setOf("Giant rat", "Guard dog", "Brute") }
    }

    /**
     * Daemonheim's Slayer creatures (the 2011 Dungeoneering/Slayer page): each name, the Slayer level it takes, and the
     * first theme it lives on past Frozen (Abandoned for all; Occult from the pyrefiend on, Warped from the seeker on,
     * the page's "appears on"). 601 gives each one definition. Members only, and only with a current assignment does a
     * kill give Slayer XP (Tasks). The death spawn is the necromancer's summon, not a room's.
     */
    data class SlayerCreature(val name: String, val level: Int, val themes: Set<Theme>)
    private val ALL = setOf(Theme.ABANDONED, Theme.FURNISHED, Theme.OCCULT, Theme.WARPED)
    val SLAYER = listOf(
        SlayerCreature("Crawling hand", 5, ALL - Theme.OCCULT - Theme.WARPED), SlayerCreature("Cave crawler", 10, ALL - Theme.OCCULT - Theme.WARPED),
        SlayerCreature("Cave slime", 17, ALL - Theme.OCCULT - Theme.WARPED), SlayerCreature("Pyrefiend", 30, ALL - Theme.WARPED),
        SlayerCreature("Night spider", 41, ALL - Theme.WARPED), SlayerCreature("Jelly", 52, ALL - Theme.WARPED),
        SlayerCreature("Spiritual guardian", 63, ALL - Theme.WARPED), SlayerCreature("Seeker", 71, ALL), SlayerCreature("Nechryael", 80, ALL),
        SlayerCreature("Edimmu", 90, ALL), SlayerCreature("Soulgazer", 99, ALL),
    )
    /** The Slayer level a Daemonheim Slayer creature, by our npc id, takes to hurt; 0 for any other. */
    fun slayerLevel(id: Int): Int = NPCDefinition.forId(id)?.name?.let { n -> SLAYER.firstOrNull { it.name == n }?.level } ?: 0

    /**
     * Each kind's swing every so many ticks, from the RuneScape Wiki's Attack rate page: every config has 4, the page's
     * standard rate, right for skeletons, dragons and most bosses. Bosses the page calls random take their own page's
     * rate (Astea Frostweb, the Hobgoblin Geomancer and the Necrolord 5; the Gravecreeper the configs' 4; To'Kash draws his
     * own, ToKash). The Unholy cursebearer's configs have Jagex's own, 5 or 4 by level.
     */
    val ATTACK_TICKS: Map<String, Int> = mapOf(
        "Forgotten warrior" to 5, "Forgotten ranger" to 5, "Forgotten mage" to 5, "Zombie" to 5, "Necromancer" to 5,
        "Ice giant" to 5, "Fire giant" to 5, "Mercenary leader" to 5, "Gluttonous behemoth" to 5, "Warped Gulega" to 5,
        "Hill giant" to 6, "Brute" to 6, "Runebound behemoth" to 6, "Rammernaut" to 6, "Dreadnaut" to 5,
        "Shadow-Forger Ihlakhizan" to 3, "Yk'Lagor the Thunderous" to 3, "Blink" to 3, "Astea Frostweb" to 5, "Necrolord" to 5,
        "Hobgoblin Geomancer" to 5, "World-gorger Shukarhazh" to 8,
    )

    /** Npc [name]'s ticks between swings, or null to keep its config's. */
    fun attackTicks(name: String?): Int? = ATTACK_TICKS[name?.trim()]

    /** Each boss's name in the cache; the skeletal trio's is its warrior's. */
    val BOSS_NAMES = mapOf(
        Boss.GLUTTONOUS_BEHEMOTH to "Gluttonous behemoth", Boss.ASTEA_FROSTWEB to "Astea Frostweb", Boss.ICY_BONES to "Icy Bones",
        Boss.LUMINESCENT_ICEFIEND to "Luminescent icefiend", Boss.PLANE_FREEZER_LAKHRAHNAZ to "Plane-freezer Lakhrahnaz",
        Boss.TOKASH_THE_BLOODCHILLER to "To'Kash the Bloodchiller",
        Boss.DIVINE_SKINWEAVER to "Divine skinweaver", Boss.HOBGOBLIN_GEOMANCER to "Hobgoblin Geomancer", Boss.BULWARK_BEAST to "Bulwark beast",
        Boss.UNHOLY_CURSEBEARER to "Unholy cursebearer", Boss.SHADOW_FORGER_IHLAKHIZAN to "Shadow-Forger Ihlakhizan",
        Boss.BALLAK_THE_PUMMELLER to "Bal'lak the Pummeller",
        Boss.RAMMERNAUT to "Rammernaut", Boss.STOMP to "Stomp", Boss.HARLAKK_THE_RIFTSPLITTER to "Har'Lakk the Riftsplitter",
        Boss.LEXICUS_RUNEWRIGHT to "Lexicus Runewright", Boss.SAGITTARE to "Sagittare", Boss.NIGHT_GAZER_KHIGHORAHK to "Night-gazer Khighorahk",
        Boss.SKELETAL_TRIO to "Skeletal warrior", Boss.RUNEBOUND_BEHEMOTH to "Runebound behemoth", Boss.GRAVECREEPER to "Gravecreeper",
        Boss.NECROLORD to "Necrolord", Boss.FLESH_SPOILER_HAASGHENAHK to "Flesh-Spoiler Haasghenahk", Boss.YKLAGOR_THE_THUNDEROUS to "Yk'Lagor the Thunderous",
        Boss.BLINK to "Blink", Boss.WARPED_GULEGA to "Warped Gulega", Boss.DREADNAUT to "Dreadnaut", Boss.HOPE_DEVOURER to "Hope devourer",
        Boss.WORLD_GORGER_SHUKARHAZH to "World-gorger Shukarhazh", Boss.KALGER_THE_WARMONGER to "Kal'Ger the Warmonger",
    )

    /**
     * Our npcs by name, each with its definitions' (id, combat level), lowest first: 601's Dungeoneering npcs, shifted,
     * Occult's bosses and their summons, and Warped's bosses in their first look and its reborn mages and warriors, which only 634
     * has (its names, some with a leading space, trimmed). World-gorger's looks with an eye shut,
     * Kal'Ger's (by weapon) and the Night-gazer's rejuvenated ones are their fights'. The gravecreeper's two lowest steps
     * are 634's npcs 532 and 533.
     */
    val byName: Map<String, List<Pair<Int, Int>>> by lazy {
        steps((Dg.npc(9711)..Dg.npc(11257)).filter { it !in NightGazer.REJUVENATED } + Dg.ported634(532..533) + Dg.ported634(11708..12088) +
            Dg.ported634(12493..12507) + Dg.ported634(12737..12766) + Dg.ported634(12848..12862) + Dg.ported634(12865..12913) +
            Dg.ported634(12941..12951))
    }
    private fun steps(ids: Iterable<Int>) = ids.mapNotNull { id -> NPCDefinition.forId(id)?.let { d -> d.name?.let { Triple(it.trim(), id, d.combatLevel) } } }
        .filter { it.third > 0 }.groupBy({ it.first }, { it.second to it.third }).mapValues { (_, l) -> l.sortedBy { it.second } }

    /**
     * A room's monster level: the party's best combat level, scaled by the size the dungeon is set for (60% for one, 8%
     * more a player), complexity (70% at 1, 6% more a step), the floor (95% on floor 1 to 120% on 60) and its size (5%
     * more a step). The wiki names all five (Dungeoneering/Monsters, 2011-11, and the main page, 2010 and 2011: "the higher
     * the floor level and/or combat level(s), the stronger the enemies"); the shares are ours, set to its two examples: a level
     * 100 at complexity 1 "will rarely encounter a monster with a level higher than, say, 60", and a lone one is "say 100
     * for a level 95 player". Hard mode's are the floor's most: a level 138's, set for five at complexity 6, whoever comes
     * (2013: "All monsters and bosses spawn at their maximum levels").
     */
    fun level(best: Int, s: DungeonSettings): Int = if (s.hard) level(Int.MAX_VALUE, s.copy(difficulty = Floors.MAX_PARTY, complexity = 6, hard = false)) else
        (minOf(best, 138) * (0.52 + 0.08 * s.difficulty) * (0.64 + 0.06 * s.complexity) * (0.95 + 0.25 * (s.floor - 1) / (Floors.LAST - 1)) *
            (1 + 0.05 * s.size.ordinal)).toInt().coerceAtLeast(1)

    /** The definition of [name] nearest [level] (from below where one is), in [theme]'s look, or null if 601 had none. */
    fun pick(name: String, level: Int, theme: Theme? = null): Int? {
        val steps = (if (theme == Theme.WARPED) WARPED_LOOKS[name] else null) ?: byName[name] ?: return null
        return (steps.lastOrNull { it.second <= level } ?: steps.first()).first
    }

    /**
     * A room's monsters: one to three for a [party] of one and one more for each further member (Dungeoneering/Monsters,
     * 2011-11), "occasionally unoccupied" (Rooms page, 2010-07), sharing a budget, so one strong
     * monster or several weak ones (Forgotten mage page, 2011): each is the room's level times 1.5 over the root of
     * their count (ours). A guardian room always has at least one. One in eight is a Slayer creature of the theme where
     * a party member has its Slayer level ([slayer], the party's best; ours: the wiki says where they live, not how
     * often or for whom). A kind whose weakest definition is half again over what the room asks (a frost dragon's is 84) does
     * not come, nor such a creature: the first floors are the weak monsters'.
     */
    fun room(theme: Theme, level: Int, guardian: Boolean, rnd: Random, slayer: Int = 0, party: Int = 1): List<Int> {
        val count = if (!guardian && rnd.nextInt(8) == 0) 0 else 1 + rnd.nextInt(2 + party)
        val names = EVERY_FLOOR + THEMED[theme].orEmpty()
        val each = (level * 1.5 / kotlin.math.sqrt(count.coerceAtLeast(1).toDouble())).toInt().coerceAtLeast(1)
        val weakest = names.associateWith { n -> pick(n, 1, theme)?.let { NPCDefinition.forId(it).combatLevel } ?: Int.MAX_VALUE }
        val most = maxOf(each * 3 / 2, weakest.values.minOrNull()!!)
        val fit = names.filter { weakest.getValue(it) <= most }
        val creatures = SLAYER.filter { theme in it.themes && it.level <= slayer && NPCDefinition.forId(pick(it.name, 1) ?: return@filter false).combatLevel <= most }.map { it.name }
        return (0 until count).mapNotNull {
            val name = if (creatures.isNotEmpty() && rnd.nextInt(8) == 0) creatures.random(rnd) else fit.random(rnd)
            pick(name, each, theme)
        }
    }
}

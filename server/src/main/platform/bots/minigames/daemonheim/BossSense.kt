package platform.bots.minigames.daemonheim

import content.minigame.dungeoneering.*
import core.api.EquipmentSlot
import core.api.hasTimerActive
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.scenery.Scenery
import core.game.world.map.RegionManager
import core.game.system.timer.impl.Frozen
import core.game.world.map.Location
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot

/**
 * What a companion knows of a floor's boss: which prayer to say against it ([pray]), which tiles to be off ([clear]), what has
 * to be done beside hitting it ([work]) and whom to hit ([pick]). Each boss's own ways are in its fight class; this only
 * reads what a player in the room could see of them.
 */
internal class BossSense private constructor(private val bot: MinigameBot, private val d: Dungeon, private val fight: BossFight) {
    private val p: Player = bot.player
    private val boss: DungeonMonster = fight.npc
    private val room: Int = boss.room
    private val archer: Boolean = DaemonheimBots.archer(p)
    private val now: Int get() = bot.now

    /** The companions in the boss's room with it, in the party's order, and this one's place among them. */
    private val mates: List<Player> = d.players.filter { it.isArtificial && it.skills.lifepoints > 0 && d.map.roomAt(it.location) == room }
    private val place: Int = mates.indexOf(p)

    private fun beside(l: Location = p.location) = Bosses.gap(boss, l) == 1
    private fun near(a: Location, b: Location, r: Int) = apart(a, b) <= r
    private fun apart(a: Location, b: Location) = maxOf(kotlin.math.abs(a.x - b.x), kotlin.math.abs(a.y - b.y))
    private fun aimedAt() = fight.target() === p
    private fun below(percent: Int) = boss.skills.lifepoints * 100 <= boss.skills.maximumLifepoints * percent

    // ---- prayer -------------------------------------------------------------------------------------------------

    /** The style to pray against now, or null for none. */
    private fun threat(): CombatStyle? = when (fight) {
        is Behemoth -> if (beside()) CombatStyle.MELEE else CombatStyle.MAGIC
        is Astea -> CombatStyle.MAGIC
        is IcyBones -> CombatStyle.MELEE
        is Icefiend -> CombatStyle.MAGIC
        is Lakhrahnaz -> CombatStyle.RANGE
        is ToKash -> CombatStyle.MELEE
        is SkeletalHorde -> fight.skeletons.filter { it.isActive && it.properties.combatPulse.getVictim() === p }.minByOrNull { it.location.getDistance(p.location) }?.getSwingHandler(false)?.type
        is Geomancer -> if (p in fight.noPrayer) null else CombatStyle.MAGIC
        is BulwarkBeast -> CombatStyle.RANGE
        is Cursebearer -> CombatStyle.MAGIC
        is Ihlakhizan -> if (beside()) CombatStyle.MELEE else CombatStyle.RANGE
        is Ballak -> if (p in fight.injured) null else if (beside() && aimedAt()) CombatStyle.MELEE else CombatStyle.MAGIC
        is Rammernaut -> CombatStyle.MELEE
        is Stomp -> if (beside() && aimedAt()) CombatStyle.MELEE else CombatStyle.RANGE
        is HarLakk -> if (p in fight.injured) null else CombatStyle.MAGIC
        is Lexicus -> if (beside() && aimedAt()) CombatStyle.MELEE else CombatStyle.MAGIC
        is Sagittare, is NightGazer -> CombatStyle.MAGIC
        // of those at it, the one the party leaves for last
        is TrioMember -> trio().filter { it.fight?.target() === p && (it.first() != TrioMember.WARRIOR || Bosses.gap(it, p.location) == 1) }.map { it.first() }.let { at ->
            when { TrioMember.WARRIOR in at && at.size == 1 -> CombatStyle.MELEE; TrioMember.ARCHER in at -> CombatStyle.RANGE; TrioMember.SORCERER in at -> CombatStyle.MAGIC; else -> null } }
        is Gravecreeper -> if (beside() && aimedAt()) CombatStyle.MELEE else CombatStyle.RANGE
        is Necrolord -> if (fight.minions.count { it.isActive && it.properties.combatPulse.getVictim() === p && Bosses.gap(it, p.location) == 1 } > 1) CombatStyle.MELEE else CombatStyle.MAGIC
        is RuneboundBehemoth -> CombatStyle.MAGIC
        // he goes by the prayer he read at his last blow: his eyeball at one who prayed against magic, his light at any other
        is FleshSpoiler -> if (if (fight.eye) fight.prey === p else fight.held === p || fight.turned && aimedAt() && fight.read[p] == CombatStyle.MAGIC) CombatStyle.MELEE else CombatStyle.MAGIC
        is YkLagor -> if (p in fight.injured) null else if (!fight.channelling && d.players.all { d.map.roomAt(it.location) != room || beside(it.location) || fight.hidden(it) }) CombatStyle.MELEE else CombatStyle.MAGIC
        is Blink -> if (fight.rushing) CombatStyle.RANGE else if (beside() && aimedAt()) CombatStyle.MELEE else CombatStyle.MAGIC
        is Dreadnaut -> if (p in fight.noProtection) null else if (aimedAt()) CombatStyle.MELEE else CombatStyle.RANGE
        is WorldGorger -> if (fight.shut() > 0) CombatStyle.MAGIC else if (beside() && aimedAt()) CombatStyle.MELEE else CombatStyle.RANGE
        is KalGer -> warmonger()
        // (nothing against the hope devourer: it feeds on prayers)
        else -> null
    }

    /** Kal'Ger's own style, till he growls at so much praying: at the next few he strikes whoever prays all but dead. */
    private fun warmonger(): CombatStyle? {
        fight as KalGer
        if (fight.anger >= KalGer.GROWLS - 1) bot.memory[ANGRY] = true else if (fight.anger <= KalGer.GROWLS / 2) bot.memory.remove(ANGRY)
        return if (ANGRY in bot.memory || p in fight.noProtection) null else fight.style
    }

    /** Keeps the prayer up that [threat] asks, a change of it seen as soon as the companion is quick. */
    fun pray() {
        val style = if (p.skills.prayerPoints <= 0) null else threat()
        if (bot.memory[SEEN] != style) {
            bot.memory[SEEN] = style
            bot.memory[PRAY_AT] = now + when (bot.profile.competence) { Competence.NOVICE -> 2..6; Competence.AVERAGE -> 1..4; Competence.SKILLED -> 1..2; Competence.ELITE -> 0..1 }.random()
        }
        if (now >= (bot.memory[PRAY_AT] as? Int ?: 0)) raise(p, style?.protectionPrayer)
    }

    // ---- footing ------------------------------------------------------------------------------------------------

    /** Whether [l] is no place to stand just now. */
    private fun bad(l: Location): Boolean = Bosses.gap(boss, l) == 0 || when (fight) {
        is Astea -> fight.rising.any { it == l }
        is IcyBones -> fight.rising.any { it == l }
        is Ihlakhizan -> fight.flashAt >= 0 && !fight.hidden(l)
        is Ballak -> fight.pools.keys.any { near(l, it, 1) }
        // the one he is after stands till he is off, then out of his way and into the wall with him
        is Rammernaut -> if (fight.charging === p && !fight.running) false else fight.inWay(l)
        is Stomp -> l in fight.shadows || l in fight.falling || fight.slow?.let { near(l, it, 1) } == true
        is HarLakk -> fight.portals.any { l in it.tiles }
        is Lexicus -> fight.barrage.any { near(l, it.at, Lexicus.SPLASH) }
        is Sagittare -> fight.rain?.let { near(l, it.first, 2) } == true
        is Gravecreeper -> creeps(l)
        is Blink -> fight.warning && !fight.hidden(l)
        is Dreadnaut -> l in fight.puddles || !aimedAt() && fight.target()?.let { near(l, it.location, 2) && fight.before(l, it.location) } == true
        is KalGer -> !crosses() && fight.form >= 3 && fight.sphere?.let { it.isActive && near(l, it.location, 1) } == true
        is Necrolord -> fight.falls.any { near(l, it, 1) }
        is RuneboundBehemoth -> fight.orbs.any { near(l, it, 1) }
        is NightGazer -> fight.slamming && Bosses.gap(boss, l) <= 1 || !fight.second && fight.lit.any { (at, out) -> out - now <= 3 && near(l, at, 2) }
        else -> false
    }

    /**
     * Off any tile that is [bad], to the nearest that is not, one it can go on fighting from if there is one; true while it
     * is at that. Never through a worse place.
     */
    fun clear(): Boolean {
        if (p.locks.isMovementLocked || hasTimerActive<Frozen>(p)) return false
        if (fight is Icefiend && fight.block >= 0) return circle()
        if (fight is KalGer && crosses()) return false
        val to = bot.memory[CLEAR] as? Location
        if (to != null) {
            if (p.location != to && p.walkingQueue.hasPath() && !bad(to) && now < (bot.memory[CLEAR_BY] as? Int ?: 0)) return true
            bot.memory.remove(CLEAR)
            bot.nextAct = now // straight back into the fight
        }
        if (!bad(p.location)) {
            // where it can't see one, till what it is about to do is over
            if (hiding()) { p.properties.combatPulse.stop(); bot.task = "out of its sight"; return true }
            return false
        }
        val way = way(if (hiding()) 14 else 8) { l, steps -> if (bad(l)) null else steps + if (archer || reach(l)) 0 else 2 } ?: return false
        go(way, "stepping clear")
        return true
    }

    /** Whether it is about to strike all it sees. */
    private fun hiding() = fight is Ihlakhizan && fight.flashAt >= 0 || fight is Blink && fight.warning

    /** Whether a blade reaches the boss from [l]: beside it, but not at a corner. */
    private fun reach(l: Location): Boolean {
        val s = boss.size(); val x = l.x - boss.location.x; val y = l.y - boss.location.y
        return (x == -1 || x == s) && y in 0 until s || (y == -1 || y == s) && x in 0 until s
    }

    /** The way, tile by tile, to the tile within [far] steps whose [cost] (null: not that one) is least. */
    private fun way(far: Int, cost: (Location, Int) -> Int?): List<Location>? {
        val from = HashMap<Location, Location?>(); from[p.location] = null
        var edge = listOf(p.location)
        var best: Location? = null; var least = Int.MAX_VALUE
        for (steps in 0..far) {
            for (l in edge) { val c = cost(l, steps) ?: continue; if (c < least) { least = c; best = l } }
            if (steps == far || least <= steps) break
            edge = edge.flatMap { l -> WAYS.mapNotNull { (x, y) ->
                Bosses.step(l, x, y)?.takeIf { it !in from && d.map.roomAt(it) == room && Bosses.gap(boss, it) > 0 }?.also { from[it] = l }
            } }
        }
        return best?.let { b -> generateSequence(b) { from[it] }.toList().asReversed().drop(1) }
    }

    private fun go(way: List<Location>, task: String) {
        p.pulseManager.clear()
        if (p.properties.combatPulse.isAttacking) p.properties.combatPulse.stop()
        bot.task = task
        if (way.isEmpty()) return
        p.settings.isRunToggled = true
        p.walkingQueue.reset(true)
        for (l in way) p.walkingQueue.addPath(l.x, l.y)
        bot.memory[CLEAR] = way.last()
        bot.memory[CLEAR_BY] = now + way.size + 2
    }

    /** The icefiend's icicles fall where one stood a tick ago: round it, each companion on a ring of its own, till its ice is gone. */
    private fun circle(): Boolean {
        fight as Icefiend
        if (fight.isDown(p)) return true
        if (p.walkingQueue.hasPath() && bot.memory[CLEAR] != null) return true
        bot.memory.remove(CLEAR)
        val ring = 1 + place.coerceAtLeast(0)
        val c = boss.centerLocation
        fun turn(l: Location) = kotlin.math.atan2((l.y - c.y).toDouble(), (l.x - c.x).toDouble())
        val at = turn(p.location)
        // on round its own way: a quarter turn or so, never back over the tiles just left
        val way = way(8) { l, steps ->
            var on = turn(l) - at; if (on < 0) on += 2 * Math.PI
            if (steps < 3 || on < 0.5 || on > 2.6) null else 100 - 4 * steps + 5 * kotlin.math.abs(Bosses.gap(boss, l) - ring)
        } ?: way(8) { l, steps -> if (steps < 3) null else 100 - steps } ?: return false
        go(way, "walking clear of the icicles")
        return true
    }

    // ---- the boss's own business ----------------------------------------------------------------------------------

    /** Anything that comes before hitting: true if the companion is at it. */
    fun work(): Boolean = when (fight) {
        is Behemoth -> guard()
        is Astea -> { change(fight.protects()); false }
        is ToKash -> thaw()
        is SkeletalHorde -> tunnels()
        is BulwarkBeast -> chip()
        is Cursebearer -> font()
        is Ballak -> lure()
        is Stomp -> charge()
        is Sagittare -> { change(CombatStyle.RANGE); false }
        is NightGazer -> light()
        is TrioMember -> { pick()?.let { change((it as DungeonMonster).let { m -> (m.fight as TrioMember).protects() }) }; false }
        is Gravecreeper -> cleanse()
        is Blink -> trip()
        is KalGer -> cross()
        else -> false
    }

    /** The skinweaver's room: a tunnel brought down when she calls for it, back to her side to be healed, and a word with her when all is quiet. */
    private fun tunnels(): Boolean {
        fight as SkeletalHorde
        if (fight.done) return place == 0 && click(boss, "talk-to", "telling the skinweaver it is over")
        val hurt = bot.hp * 100 / bot.maxHp
        if (hurt < 50) bot.memory[MENDING] = true else if (hurt >= 85) bot.memory.remove(MENDING)
        if (MENDING in bot.memory) {
            if (Bosses.gap(boss, p.location) in 1..3) return false
            val way = way(24) { l, steps -> if (Bosses.gap(boss, l) in 1..3) steps else null } ?: return false
            go(way, "back to the skinweaver to be healed")
            return true
        }
        if (!fight.callForBlock) return false
        val open = fight.tunnels()
        // whoever is nearest one of them goes; each asks it of itself alone
        val mine = open.minByOrNull { it.location.getDistance(p.location) } ?: return false
        if (mates.minByOrNull { m -> open.minOf { it.location.getDistance(m.location) } } !== p) return false
        return click(mine, "block", "bringing down a tunnel")
    }

    /** Only a pickaxe breaks the beast's plates: that in hand while there are any, and its own weapon again after. */
    private fun chip(): Boolean {
        fight as BulwarkBeast
        val held = p.equipment[EquipmentSlot.WEAPON.ordinal]
        val pick = held?.name?.contains("pickaxe") == true
        if (fight.armour <= 0) {
            val own = bot.memory[OWN] as? Int ?: return false
            bot.memory.remove(OWN)
            if (pick && bot.wield(own)) p.properties.combatPulse.stop()
            return false
        }
        if (pick) return false
        val pack = p.inventory.toArray().firstOrNull { it != null && it.name.contains("pickaxe") }
        if (pack == null) return find(Dg.locs(BulwarkBeast.ROCK))?.let { click(it, "take-pickaxe", "taking a pickaxe") } ?: false
        if (bot.wield(pack.id)) { held?.let { bot.memory[OWN] = it.id }; p.properties.combatPulse.stop() }
        return false
    }

    /** Stomp is behind his portal: each crystal to a lodestone, before he comes back the stronger; through his rubble if it is in the way. */
    private fun charge(): Boolean {
        fight as Stomp
        if (!fight.invulnerable) return false
        val crystal = Dg.obj(Stomp.CRYSTALS[fight.colour])
        val open = fight.lodestones().filterIndexed { i, _ -> !fight.charged[i] }
        val carriers = mates.filter { it.inventory.contains(crystal, 1) }
        val mine = carriers.indexOf(p)
        if (mine >= 0) {
            val at = open.getOrNull(mine) ?: open.firstOrNull() ?: return false
            return click(RegionManager.getObject(at.x, at.y, at.z, type = 10) ?: return false, "charge", "charging a lodestone")
        }
        val lying = fight.crystals.filter { it in GroundItemManager.getItems() }
        val item = lying.firstOrNull { c -> mates.filter { it !in carriers }.minByOrNull { it.location.getDistance(c.location) } === p }
        if (item == null || carriers.size >= open.size) return false
        if (way(30) { l, steps -> if (l == item.location) steps else null } == null) return clearWay()
        if (bot.task == CRYSTAL && bot.busy()) return true
        bot.pickUp(item)
        bot.task = CRYSTAL
        return true
    }

    /** Through the nearest of Stomp's rubble. */
    private fun clearWay(): Boolean {
        val rock = (fight as Stomp).rocks.minByOrNull { it.getDistance(p.location) } ?: return false
        return click(RegionManager.getObject(rock.x, rock.y, rock.z, type = 10) ?: return false, "mine", "breaking a rock")
    }

    /** What the night-gazer takes goes by the pillars alight: each that is out to the companion nearest it. */
    private fun light(): Boolean {
        fight as NightGazer
        if (fight.second) return false
        val out = fight.pillars().filter { it !in fight.lit }
        val free = mates.toMutableList()
        for (l in out) {
            val who = free.minByOrNull { it.location.getDistance(l) } ?: return false
            free -= who
            if (who === p) return click(RegionManager.getObject(l.x, l.y, l.z, type = 10) ?: return false, "light", "lighting a pillar")
        }
        return false
    }

    /** The trio still up, the sorcerer first, then the archer, the warrior last: the order the party fells them in. */
    private fun trio(): List<DungeonMonster> = (fight as TrioMember).trio.filter { it.isActive && it.skills.lifepoints > 0 }.sortedBy { ORDER.indexOf(it.first()) }
    private fun DungeonMonster.first() = (fight as TrioMember).first

    /** Whether [l] is by a plinth of the gravecreeper's that burns, or that is about to. */
    private fun creeps(l: Location): Boolean {
        fight as Gravecreeper
        return fight.fire?.let { near(l, it, 1) } == true || (fight.pools + fight.glowing).any { (x, y) -> near(l, fight.plinthAt(x, y), 1) }
    }

    /** Each tomb that glows blessed by the companion nearest it, before its plinth burns for the rest of the fight. */
    private fun cleanse(): Boolean {
        fight as Gravecreeper
        if (fight.phase == Gravecreeper.Phase.FIGHTS || p.skills.prayerPoints < 2 * Gravecreeper.BLESSING) return false
        val free = mates.filter { it.skills.prayerPoints >= 2 * Gravecreeper.BLESSING }.toMutableList()
        for ((x, y) in fight.glowing) {
            val tomb = fight.tomb(x, y) ?: continue
            val who = free.minByOrNull { it.location.getDistance(tomb.location) } ?: return false
            free -= who
            if (who === p) return click(tomb, "cleanse", "blessing a tomb")
        }
        return false
    }

    /**
     * Blink runs too fast to be hit, along one of the lines the sunken pillars stand on: one raised before him brings him down. Between his
     * runs each companion waits by pillars of its own, that every line may have someone near.
     */
    private fun trip(): Boolean {
        fight as Blink
        if (!fight.rushing) return false
        if (p.properties.combatPulse.isAttacking) p.properties.combatPulse.stop()
        val ahead = fight.ahead()
        if (ahead.isNotEmpty() && fight.raised?.location !in ahead) {
            // the pillar before him that one of the party is the soonest at, if that is before him
            val sunken = ahead.mapIndexedNotNull { i, l -> RegionManager.getObject(l)?.takeIf { it.id in SUNKEN }?.let { it to i } }
            val best = sunken.flatMap { (s, i) -> mates.map { Triple(it, s, apart(it.location, s.location) - i) } }.minByOrNull { it.third }
            if (best?.first === p) return click(best.second, "raise", "raising a pillar")
        }
        if (ahead.isEmpty()) {
            val (x, y) = POSTS[place.coerceAtLeast(0) % POSTS.size]
            val post = d.map.tile(room, x, y)
            if (!near(p.location, post, 0) && !p.walkingQueue.hasPath()) way(24) { l, _ -> apart(l, post) }?.let { go(it, "waiting for Blink") }
        }
        return true
    }

    /**
     * Whether Kal'Ger is where this companion cannot get at him from here: over the lava with his staff and his bow, which only a bow
     * minds, and with his blades on the near side, where he burns the whole party for one who stays behind.
     */
    private fun crosses(): Boolean {
        fight as KalGer
        if (fight.busy || fight.burning) return false
        return when (fight.form) { 3, 5 -> !archer && bot.hp > KalGer.SPHERE_HURTS && !fight.past(p.location); 4, 6 -> fight.past(p.location); else -> false }
    }

    /** Over the lava, by the only way there is: into his sphere. */
    private fun cross(): Boolean {
        fight as KalGer
        if (!crosses()) return false
        val to = fight.sphere?.takeIf { it.isActive }?.location ?: return false
        if (p.locks.isMovementLocked) return true
        go(way(30) { l, _ -> apart(l, to) } ?: return false, "into the sphere, over the lava")
        return true
    }

    /** The rot has worn its skill down: to the font, though the cursebearer heals by it. */
    private fun font(): Boolean {
        fight as Cursebearer
        val skill = if (archer) Skills.RANGE else Skills.ATTACK
        val rot = fight.rot[p] ?: return false
        if (rot.times < Cursebearer.CLEANSED_FROM || p.skills.getLevel(skill) * 100 > p.skills.getStaticLevel(skill) * 60) return false
        val font = find(Dg.locs(Cursebearer.FONT)) ?: return false
        return click(font, "recharge-stats", "at the font")
    }

    /**
     * Bal'lak minds whoever fights him defensively and claps his hammers on whoever is beside that one: an archer of the party does, and
     * keeps away from him, going where he must cross the fumes to come after it.
     */
    private fun lure(): Boolean {
        fight as Ballak
        val tank = mates.firstOrNull { DaemonheimBots.archer(it) } ?: mates.first()
        val styles = p.getExtension<WeaponInterface>(WeaponInterface::class.java)?.weaponInterface?.attackStyles.orEmpty()
        val want = if (p === tank) styles.firstOrNull { it.style == WeaponInterface.STYLE_DEFENSIVE || it.style == WeaponInterface.STYLE_LONG_RANGE } else styles.firstOrNull { it.style == WeaponInterface.STYLE_AGGRESSIVE }
        if (want != null && p.properties.attackStyle?.style != want.style) p.properties.attackStyle = want
        if (!aimedAt()) return false
        val pools = fight.pools.keys
        val worn = pools.isEmpty() || pools.any { Bosses.gap(boss, it) <= 1 }
        val close = archer && Bosses.gap(boss, p.location) <= 2
        if (worn && !close) return false
        val way = way(12) { l, steps -> if (bad(l) || steps == 0 || archer && Bosses.gap(boss, l) < 4) null else steps + if (!worn && pools.none { beyond(l, it) }) 6 else 0 } ?: return false
        go(way, "leading him over the fumes")
        return true
    }

    /** Whether the boss, coming up to [l] the straight way, has [c] beside or under him when he is there. */
    private fun beyond(l: Location, c: Location): Boolean {
        val s = boss.size(); var x = boss.location.x; var y = boss.location.y
        for (n in 0 until 16) {
            val dx = if (l.x < x) l.x - x else maxOf(0, l.x - (x + s - 1)); val dy = if (l.y < y) l.y - y else maxOf(0, l.y - (y + s - 1))
            if (maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) <= 1) break
            x += Integer.signum(dx); y += Integer.signum(dy)
        }
        val gx = maxOf(0, x - c.x, c.x - (x + s - 1)); val gy = maxOf(0, y - c.y, c.y - (y + s - 1))
        return maxOf(gx, gy) <= 1
    }

    /** The nearest of the room's locs with one of [ids]. */
    private fun find(ids: IntArray): Scenery? = d.map.roomBase(room).let { b -> (0 until 16).flatMap { x -> (0 until 16).mapNotNull { y -> RegionManager.getObject(b.transform(x, y, 0))?.takeIf { it.id in ids } } } }
        .minByOrNull { it.location.getDistance(p.location) }

    /** The behemoth is about to feed: one companion in the way of each carcass nobody stands by, an archer first. */
    private fun guard(): Boolean {
        fight as Behemoth
        if (fight.ateToFull || !below(60)) return false
        // each carcass to its own companion, by their order, while anyone else is by none
        val people = d.players.filter { it !in mates && d.map.roomAt(it.location) == room }
        val open = fight.carcasses.filter { c -> people.none { near(it.location, c, 2) } }
        val order = mates.sortedBy { if (DaemonheimBots.archer(it)) 0 else 1 }
        val c = open.getOrNull(order.indexOf(p)) ?: return false
        if (near(p.location, c, 2)) return false
        val way = way(24) { l, steps -> if (!near(l, c, 2) || bad(l)) null else steps } ?: return false
        go(way, "standing by a carcass")
        return true
    }

    /** Someone is frozen solid and this one is not. */
    private fun thaw(): Boolean {
        fight as ToKash
        if (fight.frozen(p)) return false
        val block = d.players.firstNotNullOfOrNull { fight.block(it) } ?: return false
        return click(block, "free", "breaking a friend's ice")
    }

    /** A click on [node], and again only once the last has come to nothing. */
    private fun click(node: Node, option: String, task: String): Boolean {
        if (bot.task == task && bot.busy()) return true
        if (now < (bot.memory[CLICK_AT] as? Int ?: 0)) return true
        bot.memory[CLICK_AT] = now + 2
        if (p.properties.combatPulse.isAttacking) p.properties.combatPulse.stop()
        bot.task = task
        return bot.interact(node, option)
    }

    /** An archer has a blade in the pack: that in hand while the boss prays against arrows, the bow otherwise. */
    private fun change(against: CombatStyle?) {
        val pack = p.inventory.toArray().filterNotNull()
        val want = if (against == CombatStyle.RANGE && archer) pack.firstOrNull { it.name.contains("longsword") }
            else if (against != CombatStyle.RANGE && !archer) pack.firstOrNull { it.name.contains("shortbow") && !it.name.contains("(u)") }?.takeIf { (p.equipment[EquipmentSlot.AMMO.ordinal]?.amount ?: 0) > 0 } else null
        want?.let { if (bot.wield(it.id)) p.properties.combatPulse.stop() }
    }

    private fun blade() = p.inventory.toArray().firstOrNull { it != null && it.name.contains("longsword") }

    /** Whom to hit before all others, or null to go by the party's own order. */
    fun pick(): NPC? = when (fight) {
        // while she prays against its style, her spiders
        is Astea -> if (fight.protects() == style()) fight.spiders.minByOrNull { it.location.getDistance(p.location) } else null
        is SkeletalHorde -> fight.skeletons.filter { it.isActive && it.skills.lifepoints > 0 }
            .minByOrNull { (if (it.properties.combatPulse.getVictim() === p) 0.0 else 3.0) + it.location.getDistance(p.location) }
        is TrioMember -> trio().let { all -> all.firstOrNull { DaemonheimBots.archer(p) && blade() != null || (it.fight as TrioMember).protects() != style() } ?: all.firstOrNull() }
        is Lexicus -> fight.books.filter { it.isActive && it.skills.lifepoints > 0 }.minByOrNull { it.location.getDistance(p.location) }
        else -> null
    }

    /** Whether the boss itself is not to be struck at all now. */
    fun spared(): Boolean = fight is SkeletalHorde || fight is Stomp && fight.invulnerable || fight is Lexicus && !fight.attackable(p, false) || fight is Blink && fight.rushing || fight is KalGer && fight.busy || fight is Gravecreeper && fight.phase != Gravecreeper.Phase.FIGHTS

    private fun style() = if (DaemonheimBots.archer(p)) CombatStyle.RANGE else CombatStyle.MELEE

    companion object {
        private const val SEEN = "dg:threat"
        private const val PRAY_AT = "dg:prayAt"
        private const val CLEAR = "dg:clearTo"
        private const val CLEAR_BY = "dg:clearBy"
        private const val MENDING = "dg:mending"
        private const val OWN = "dg:own"
        private const val ANGRY = "dg:angry"
        private val SUNKEN by lazy { Dg.locs(Blink.SUNKEN) }
        /** Where companions wait for Blink, by the pillars he comes to first (ours): his two outer lines each way, and the inner ones. */
        private val POSTS = listOf(4 to 10, 10 to 4, 5 to 5, 7 to 7)
        private const val CRYSTAL = "fetching a crystal"
        private const val CLICK_AT = "dg:clickAt"
        private val ORDER = listOf(TrioMember.SORCERER, TrioMember.ARCHER, TrioMember.WARRIOR)
        private val WAYS = listOf(0 to 1, 1 to 0, 0 to -1, -1 to 0, 1 to 1, 1 to -1, -1 to 1, -1 to -1)
        private val PROTECT = listOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)

        /** What [bot] makes of the boss it is in the room of, or null. */
        fun of(bot: MinigameBot, d: Dungeon): BossSense? {
            val boss = d.bossMonster?.takeIf { it.isActive && d.map.roomAt(bot.player.location) == it.room && bot.player.skills.lifepoints > 0 } ?: return null
            return BossSense(bot, d, boss.fight ?: return null)
        }

        /** Away from a boss: no prayers, and its own weapon back in hand if it had another out for the boss's sake. */
        fun rest(bot: MinigameBot) {
            val p = bot.player
            raise(p, null)
            if (p.properties.combatPulse.isAttacking) return
            (bot.memory.remove(OWN) as? Int)?.let { if (bot.wield(it)) return }
            if (DaemonheimBots.archer(p) || (p.equipment[EquipmentSlot.AMMO.ordinal]?.amount ?: 0) == 0) return
            p.inventory.toArray().firstOrNull { it != null && it.name.contains("shortbow") && !it.name.contains("(u)") }?.let { bot.wield(it.id) }
        }

        /** [prayer] up and no other protection, or none. */
        fun raise(p: Player, prayer: PrayerType?) {
            for (o in PROTECT) if (o != prayer && p.prayer.get(o)) p.prayer.toggle(o)
            if (prayer != null && !p.prayer.get(prayer) && p.skills.getStaticLevel(Skills.PRAYER) >= prayer.level) p.prayer.toggle(prayer)
        }
    }
}

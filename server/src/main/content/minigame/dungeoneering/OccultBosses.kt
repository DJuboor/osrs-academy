package content.minigame.dungeoneering

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.timer.impl.Frozen
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Sounds

/**
 * The Occult bosses' fights (floors 36-47), as the 2011 wiki's boss pages tell them (README), with a fan server's boss
 * scripts for which seq and spot is whose and for the numbers the wiki never gave (named so). The bosses, their summons
 * and most of their seqs and spots only 634 has: an npc goes by 634's id (Dg.npc634), a seq or spot by 634's id where
 * 601 has none of that number. 634 gives each boss one definition per level step (15), the skeletal trio's in threes
 * (protection from melee, ranged, magic) and the runebound behemoth's in eight looks (the prayers it has up).
 */
object OccultBosses {
    /** The level step (0-14) of our npc [id] in the family of 634's [first] whose steps come [per] ids apart. */
    fun step(id: Int, first: Int, per: Int = 1): Int = ((Dg.id634(id) ?: first) - first) / per

    /** Players standing in [fight]'s npc's footprint. */
    fun under(fight: BossFight): List<Player> {
        val n = fight.npc; val s = n.size()
        return fight.party().filter { it.location.x - n.location.x in 0 until s && it.location.y - n.location.y in 0 until s }
    }
}

/**
 * The skeletal trio, as the game had it from 2010 to 2012 (the wiki's revisions, Tip.It, RuneHQ, RSBandB, Jagex's files): a
 * warrior with a two-handed sword (6 ticks a swing), a sorcerer casting Earth Wave and an archer (4 each), all three at once.
 * Each prays against one style at a time, which then does nothing to it, and changes at random, each by itself, so two or
 * all may pray alike. Each is weak where the combat triangle has it (Jagex's bonuses, npc_configs.json). A player's own
 * protection prayer stops each one's hits; binding holds them, whatever they pray. They "tend to pile onto one target",
 * then turn to another all at once; the warrior turns by himself too, "much like Commander Zilyana". One's death
 * changes nothing for the others; the last to die ends the fight and gives the drop. None says anything.
 * No source gives how often they change: one tick in [CHANGE] each is a fan server's, and fits every player's "every few
 * seconds"; one in three of its picks is the prayer it has. Ours: how often they turn, [TURN] and [WARRIOR_TURN], and the
 * warrior's Attack, a third of the others' level ("very low": he hits hard but seldom).
 */
open class TrioMember(npc: DungeonMonster, val first: Int) : BossFight(npc) {
    /** The three of them, and whom they all go for. */
    class Band(val members: List<DungeonMonster>) {
        var mark: Player? = null; private set
        /** How often they have all turned. */
        var turns = 0; private set
        private val alive get() = members.filter { it.isActive && it.skills.lifepoints > 0 }.map { it.fight as TrioMember }

        /** Settles, once a tick, whom they go for: whoever one of them fights first, till they all turn to another. */
        fun lead(by: TrioMember) {
            val alive = alive
            if (alive.firstOrNull() !== by) return
            val foes = by.foes()
            if (mark !in foes) mark = alive.firstNotNullOfOrNull { m -> m.target()?.takeIf { it in foes } }
            else if (foes.size > 1 && RandomFunction.random(TURN) == 0) {
                mark = foes.filter { it !== mark }.random()
                turns++
                alive.forEach { it.own = null }
            }
        }
    }
    var band = Band(listOf(npc))
    val trio: List<DungeonMonster> get() = band.members
    /** Whom the warrior has turned to by himself. */
    private var own: Player? = null
    /** Its attacks, prayer picks and turns by itself so far. */
    var swings = 0; private set
    var picks = 0; private set
    var turns = 0; private set

    /** Which prayer its look has: 0 melee, 1 ranged, 2 magic (634's head icons in that order). */
    fun look(): Int = ((Dg.id634(npc.id) ?: first) - first) % 3
    fun protects(): CombatStyle = when (look()) { 0 -> CombatStyle.MELEE; 1 -> CombatStyle.RANGE; else -> CombatStyle.MAGIC }
    private fun step() = OccultBosses.step(npc.id, first, 3)
    /** Its highest hit. */
    val most: Int get() = (if (first == ARCHER) MOST_ARCHER else MOST)[step()]

    override val handler = object : MultiSwingHandler(when (first) {
        WARRIOR -> SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13052))
        SORCERER -> SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14209), Bosses.gfx(2716), Graphics(Dg.spot(2726), 60), shot(2721, 51))
        else -> SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(13037), Graphics(Dg.spot(2486), 96), null, shot(2487, 41))
    }) {
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = most
        override fun rollHit(max: Int): Int = CombatSwingHandler.rollHit(max)
        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            swings++
            if (first == WARRIOR && RandomFunction.random(WARRIOR_TURN) == 0)
                foes().filter { it !== victim }.randomOrNull()?.let { own = it; turns++ }
            return super.swing(entity, victim, state)
        }
        override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
            super.visualize(entity, victim, state)
            if (first == SORCERER) playGlobalAudio(entity.location, Sounds.EARTHWAVE_CAST_AND_FIRE_134)
        }
        override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
            super.visualizeImpact(entity, victim, state)
            if (first == SORCERER && victim != null) playGlobalAudio(victim.location, Sounds.EARTHWAVE_HIT_135)
        }
    }

    /** Prays [look], life points kept. */
    fun pray(look: Int) {
        npc.transformWithHpCarryover(Dg.npc634(first + 3 * step() + look))
        npc.properties.protectStyle = protects()
    }

    override fun spawned() { pray(RandomFunction.random(3)) }

    override fun tick(): Boolean {
        if (RandomFunction.random(CHANGE) == 0) {
            picks++
            RandomFunction.random(3).let { if (it != look()) pray(it) }
        }
        band.lead(this)
        val foes = foes()
        if (own !in foes) own = null
        val foe = own ?: band.mark
        if (foe != null && foe in foes && target() !== foe) npc.attack(foe)
        return false
    }

    /** Whom it may go for: the party in its room that it can see. */
    private fun foes() = party().filter { npc.canSelectTarget(it) }

    override fun ends(): Boolean = trio.all { it === npc || !it.isActive || it.skills.lifepoints <= 0 }

    companion object {
        const val WARRIOR = 11940; const val SORCERER = 11999; const val ARCHER = 12044
        const val CHANGE = 15
        const val TURN = 25
        const val WARRIOR_TURN = 3
        /**
         * The warrior's and the sorcerer's highest hits by level step, ten times ours in 2010-12: 200, 361, 600, 733 and 750 at
         * the first, third, ninth, twelfth and thirteenth (players' figures on the wiki and forums); a straight line between and past them (ours).
         */
        val MOST = listOf(20, 28, 36, 40, 44, 48, 52, 56, 60, 64, 69, 73, 75, 77, 78)
        /** The archer's: 228 at the third step, 500 at the twelfth and thirteenth. */
        val MOST_ARCHER = listOf(13, 18, 23, 26, 29, 32, 35, 38, 41, 44, 47, 50, 50, 51, 52)

        /** 601's spot [id], shot as Earth Wave's and an arrow are, leaving at cycle [leaves]. */
        private fun shot(id: Int, leaves: Int) = Projectile.create(null as Entity?, null, Dg.spot(id), 40, 36, leaves, 35)
    }
}

/** The trio's warrior, the floor's boss: it brings the sorcerer and the archer, at its own level step. */
class SkeletalTrio(npc: DungeonMonster) : TrioMember(npc, WARRIOR) {
    override fun spawned() {
        super.spawned()
        val step = OccultBosses.step(npc.id, WARRIOR, 3)
        // the fan server's spawn tiles
        val others = listOf(Triple(SORCERER, 7, 6), Triple(ARCHER, 7, 9)).map { (first, x, y) ->
            DungeonMonster(Dg.npc634(first + 3 * step), dungeon.map.tile(npc.room, x, y), dungeon, npc.room, boss = true).also {
                it.fight = TrioMember(it, first); it.init()
            }
        }
        band = Band(listOf(npc) + others)
        others.forEach { (it.fight as TrioMember).band = band }
    }
}

/**
 * Gravecreeper (wiki): melee and ranged; "Burrnnn!" sets the ground about him alight, burning and draining prayer from
 * whoever stands there; he burrows ("Digggggg"), lighting plinths about the room whose tombs flare when he comes up,
 * the plinths staying alight till a player cleanses the tomb with prayer. The fan server's: a burn every 17 ticks at
 * most, a 3 by 3 for 17 ticks, every second tick 10% to 25% of his max hit and two prayer points from whoever is on it,
 * their prayers off; a burrow one special in five and at his first killing blow ("Brrainnns", left with 1 life point,
 * no specials after); each plinth lit with a chance of three in fifteen a player, its tomb hitting up to a tenth of
 * life points within two tiles as he comes up; cleansing costs a prayer point. Ours: a lit tomb keeps its Cleanse till
 * cleansed (the fan server's flares for seven seconds).
 */
class Gravecreeper(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14503)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(14504), null, null, Bosses.shot(2753)),
    )
    /** Each burning 3 by 3's middle and the tick it goes out (a lit plinth's never does). */
    val burns = HashMap<Location, Int>()
    /** The lit plinths, by their index (x, y) in the 4 by 4 grid. */
    val lit = HashSet<Pair<Int, Int>>()
    var burrowed = 0; private set
    var lastStand = false; private set

    override fun hit(state: BattleState) {
        if (lastStand || state.estimatedHit + maxOf(0, state.secondaryHit) < npc.skills.lifepoints) return
        state.neutralizeHits()
        npc.skills.lifepoints = 1
        lastStand = true
        burrow("Brrainnns")
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        burns.entries.removeIf { now >= it.value }
        if (now % 2 == 0) for (c in burns.keys) {
            sendGraphics(Graphics(133), c)
            for (p in party()) if (AbandonedBosses.near(p.location, c, 1)) {
                val m = max(CombatStyle.MELEE, p)
                p.impactHandler.manualHit(npc, maxOf(1, RandomFunction.random(m / 10, m / 4 + 1)), HitsplatType.NORMAL)
                p.skills.decrementPrayerPoints(2.0)
                if (p.prayer.active.isNotEmpty()) p.prayer.reset()
            }
        }
        if (burrowed > 0) {
            if (--burrowed == 0) emerge()
            return true
        }
        if (!lastStand && specialDue(17..30)) {
            if (RandomFunction.random(5) == 0) burrow(listOf("Burrrrrry", "Digggggg").random()) else burn()
            return burrowed > 0
        }
        return false
    }

    fun burn() {
        npc.sendChat("Burrnnn!")
        val at = npc.location
        runTask(npc, 1) { burns[at] = getWorldTicks() + 17 }
    }

    fun burrow(shout: String) {
        npc.sendChat(shout)
        stopFighting()
        animate(npc, Bosses.anim(14507))
        for (x in 0..3) for (y in 0..3) {
            if (x to y in lit || RandomFunction.random(15) >= 3 * dungeon.partySize) continue
            val s = plinth(x, y) ?: continue
            SceneryBuilder.replace(s, s.transform(Dg.like(s.id, Dg.loc601(s.id)!! + 1)))
            lit += x to y
            tomb(x, y)?.let { t -> SceneryBuilder.replace(t, t.transform(Dg.like(t.id, Dg.loc601(t.id)!! + 1))); sendGraphics(Bosses.gfx(2752), t.location) }
        }
        burrowed = 10
        runTask(npc, 2) { npc.isInvisible = true }
    }

    private fun emerge() {
        val (x, y) = 3 + 3 * RandomFunction.random(4) to 3 + 3 * RandomFunction.random(4)
        npc.properties.teleportLocation = dungeon.map.tile(npc.room, x, y)
        npc.isInvisible = false
        animate(npc, Bosses.anim(14506))
        for ((i, j) in lit) {
            val p = plinth(i, j)?.location ?: continue
            if (p in burns && burns[p] == Int.MAX_VALUE) continue
            burns[p] = Int.MAX_VALUE
            val t = tomb(i, j)?.location ?: continue
            sendGraphics(Bosses.gfx(2751), t)
            for (pl in party()) if (AbandonedBosses.near(pl.location, t, 2))
                pl.impactHandler.manualHit(npc, 1 + RandomFunction.random(maxOf(1, pl.skills.maximumLifepoints / 10)), HitsplatType.NORMAL)
        }
    }

    fun plinth(x: Int, y: Int): Scenery? {
        val l = dungeon.map.tile(npc.room, 3 + 3 * x, 3 + 3 * y)
        return RegionManager.getObject(l.x, l.y, l.z, type = 22)?.takeIf { it.location == l }
    }

    fun tomb(x: Int, y: Int): Scenery? {
        val (tx, ty) = TOMBS[y][x]
        val l = dungeon.map.tile(npc.room, tx, ty)
        return RegionManager.getObject(l.x, l.y, l.z, type = 10)?.takeIf { it.location == l }
    }

    /** [p] cleanses the lit tomb [s]: its plinth goes out. */
    fun cleanse(p: Player, s: Scenery) {
        val (x, y) = lit.firstOrNull { (i, j) -> tomb(i, j)?.location == s.location } ?: return
        animate(p, 645)
        sendMessage(p, "Blessing the grave costs prayer points, but evil retreats.")
        p.skills.decrementPrayerPoints(1.0)
        lit -= x to y
        SceneryBuilder.replace(s, s.transform(Dg.like(s.id, Dg.loc601(s.id)!! - 1)))
        plinth(x, y)?.let { pl ->
            SceneryBuilder.replace(pl, pl.transform(Dg.like(pl.id, Dg.loc601(pl.id)!! - 1)))
            burns.remove(pl.location)
            sendGraphics(Bosses.gfx(2320), pl.location)
        }
    }

    override fun died() { burns.clear(); npc.isInvisible = false }

    companion object {
        /** Each plinth's tomb ([y][x], the plinths at 3 + 3x, 3 + 3y): the fan server's table. */
        val TOMBS = listOf(listOf(2 to 2, 6 to 2, 9 to 2, 13 to 2), listOf(2 to 6, 7 to 7, 8 to 7, 13 to 6),
            listOf(2 to 9, 7 to 8, 8 to 8, 13 to 9), listOf(2 to 13, 6 to 13, 9 to 13, 13 to 13))
        /** The tombs lit (each 634 tomb's next id). */
        val LIT_TOMBS = listOf(54440, 54442, 54446, 54448, 54452, 54454, 54456)
    }
}

/**
 * Necrolord (wiki): stands behind a barrier, so magic and ranged; casts in magic, binds whoever stands where his bind
 * lands, wearies them ("You feel weary.", their run energy halved) and raises skeletal minions, one for each player;
 * they fall back to dust when nobody fights him for a while. The fan server's: his blast two times in four, the bind
 * (8 ticks) or the weary blast otherwise, on the 3 by 3 round where the target stood; minions one swing in ten, put
 * back after 50 ticks out of combat. Ours: the bind or the weary blast and the minions every 10 to 16 ticks he fights.
 */
class Necrolord(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14209), Bosses.gfx(2716), Bosses.gfx(2726), Bosses.shot(2721)))
    val minions = ArrayList<DungeonMonster>()
    private var idle = 0

    override fun spawned() { npc.isWalks = false; npc.setNeverWalks(true) }

    override fun tick(): Boolean {
        minions.removeIf { !it.isActive || it.skills.lifepoints <= 0 }
        if (!npc.inCombat() && minions.isNotEmpty()) { if (++idle >= 50) { minions.forEach { poofClear(it) }; minions.clear(); idle = 0 } } else idle = 0
        if (!specialDue(10..16)) return false
        val t = target() ?: return false
        when (RandomFunction.random(3)) {
            0 -> raise()
            else -> blast(t, RandomFunction.random(2) == 0)
        }
        return false
    }

    /** The bind ([bind]) or the weary blast at where [t] stands. */
    fun blast(t: Player, bind: Boolean) {
        val at = t.location
        animate(npc, Animation(if (bind) 710 else 729)); npc.graphics(Graphics(if (bind) 177 else 167, 65))
        Projectile.create(npc.location, at, if (bind) 178 else 168, 40, 18, 55, 70, 5, 0).send()
        runTask(npc, 2) {
            for (p in party()) if (AbandonedBosses.near(p.location, at, 1)) {
                p.graphics(Graphics(if (bind) 179 else 169, 60))
                if (bind) { if (!hasTimerActive<Frozen>(p)) registerTimer(p, spawnTimer<Frozen>(8, true)); continue }
                sendMessage(p, "You feel weary.")
                p.settings.updateRunEnergy(p.settings.runEnergy / 2)
                p.impactHandler.manualHit(npc, 1 + RandomFunction.random(max(CombatStyle.MAGIC, p)), HitsplatType.NORMAL)
            }
        }
    }

    /** A skeletal minion for each player, by the room's west or east side (the fan server's tiles). */
    fun raise() {
        val tiles = (0 until dungeon.partySize).mapNotNull {
            val near = dungeon.map.tile(npc.room, if (RandomFunction.random(2) == 0) 5 else 10, 5)
            FurnishedBosses.free(this).filter { AbandonedBosses.near(it, near, 4) }.randomOrNull()
        }
        for (l in tiles) Projectile.create(npc.location, l, Dg.spot(2590), 65, 0, 30, 60, 16, 0).send()
        runTask(npc, 2) {
            val id = Monsters.pick("Skeletal minion", dungeon.monsterLevel) ?: return@runTask
            for (l in tiles) {
                sendGraphics(Bosses.gfx(2399), l)
                minions += DungeonMonster(id, l, dungeon, npc.room).also { it.init(); target()?.let { t -> it.attack(t) } }
            }
        }
    }

    override fun died() { minions.filter { it.isActive }.forEach { poofClear(it) }; minions.clear() }
}

/**
 * Runebound behemoth (wiki): prays against all three styles, so it can't be hurt in a style till a player deactivates
 * that style's crystal in the room; it fights in all three, tramples whoever stands under it, and roars
 * ("Raaaaawr!") an acid rain about each player. The fan server's: a crystal takes the prayer down for 25 ticks and is
 * spent for 50; the rain is four tiles about each player, landing three ticks after the roar's third flash for 60% to
 * 100% of its max hit, and puts its prayers back; it picks a style its target doesn't pray against. Ours: the rain
 * every 25 to 40 ticks it fights.
 */
class RuneboundBehemoth(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14423)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14427), null, Bosses.gfx(2417), Bosses.shot(2414)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Bosses.anim(14424), Bosses.gfx(2394), Bosses.gfx(2396), Bosses.shot(2395)),
    )
    private val step = OccultBosses.step(npc.id, LOOKS) % 15
    /** The tick each crystal (melee, ranged, magic) was deactivated, or null while charged. */
    val spent = arrayOfNulls<Int>(3)
    private var roar = 0
    private val rain = ArrayList<Location>()

    /** Whether its prayer against style [i] (0 melee, 1 ranged, 2 magic) is down. */
    fun down(i: Int): Boolean = spent[i]?.let { getWorldTicks() - it < 25 } ?: false

    override fun spawned() { look() }

    /** Its look for the prayers it has up (the fan server's offsets from the all-prayers look). */
    fun look() {
        val m = !down(0); val r = !down(1); val g = !down(2)
        val off = when {
            m && r && g -> 60; m && r -> 0; m && g -> 30; r && g -> 45; m -> 105; r -> 75; g -> 90; else -> 15
        }
        val id = Dg.npc634(LOOKS + off + step)
        if (npc.id != id) npc.transformWithHpCarryover(id)
    }

    override fun hit(state: BattleState) {
        val i = when (state.style) { CombatStyle.MELEE -> 0; CombatStyle.RANGE -> 1; CombatStyle.MAGIC -> 2; else -> return }
        if (!down(i)) state.neutralizeHits()
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        for (i in 0..2) { val at = spent[i] ?: continue; if (now - at == 25) look(); if (now - at >= 50) recharge(i) }
        if (roar > 0) { roarStep(); return true }
        val under = OccultBosses.under(this)
        if (under.isNotEmpty() && now % 5 == 0) {
            animate(npc, Bosses.anim(14426))
            for (p in under) { p.impactHandler.manualHit(npc, RandomFunction.random(max(CombatStyle.MELEE, p) + 1), HitsplatType.NORMAL); sendMessage(p, "The beast tramples you.") }
            return true
        }
        if (specialDue(25..40)) { npc.sendChat("Raaaaaaaaaaaaaaaaaaaaaaaaaawr!"); stopFighting(); roar = 1; return true }
        return false
    }

    private fun roarStep() {
        when (roar++) {
            1 -> npc.graphics(Bosses.gfx(2769))
            4 -> npc.graphics(Bosses.gfx(2770))
            5 -> {
                npc.graphics(Bosses.gfx(2771))
                val free = FurnishedBosses.free(this, 0, 15)
                for (p in party()) free.filter { AbandonedBosses.near(it, p.location, 2) }.shuffled().take(4).forEach { l ->
                    rain += l; Projectile.create(npc.location, l, Dg.spot(2414), 120, 0, 20, 90, 20, 0).send()
                }
            }
            8 -> {
                for (l in rain) sendGraphics(Bosses.gfx(2399), l)
                for (p in party()) if (p.location in rain) {
                    val m = max(CombatStyle.MAGIC, p)
                    p.impactHandler.manualHit(npc, RandomFunction.random(m * 6 / 10, m + 1), HitsplatType.NORMAL)
                }
                rain.clear(); roar = 0
                for (i in 0..2) if (down(i)) spent[i] = getWorldTicks() - 25
                look()
            }
        }
    }

    /** [p] deactivates crystal [s]. */
    fun deactivate(p: Player, s: Scenery) {
        val i = CRYSTALS.indexOf(Dg.loc601(s.id)).takeIf { it >= 0 } ?: return
        if (spent[i] != null) { sendMessage(p, "The crystal has no power left."); return }
        animate(p, 832)
        spent[i] = getWorldTicks()
        SceneryBuilder.replace(s, s.transform(Dg.like(s.id, SPENT[i])), 50)
        party().forEach { sendMessage(it, "The ${NAMES[i]} artifact has been deactivated!") }
        look()
    }

    private fun recharge(i: Int) {
        spent[i] = null
        party().forEach { sendMessage(it, "The ${NAMES[i]} artifact has been re-charged!") }
        look()
    }

    companion object {
        /** 634's first look (its melee and ranged prayers up), its others 15 apart. */
        const val LOOKS = 11752
        /** The crystals of the warrior, ranger and mage (634's), charged and spent. */
        val CRYSTALS = listOf(53977, 53979, 53978)
        val SPENT = listOf(53980, 53982, 53981)
        val NAMES = listOf("Melee", "Range", "Magic")
    }
}

/**
 * Yk'Lagor the Thunderous (wiki): eight mysterious mages channel their power into him, and he can't be fought while
 * they do; once four are distracted (fighting, or dead) he shouts "MY TURN!", strikes everyone and the mages, and comes
 * for the party. "Come closer!" pulls everyone not hidden behind a pillar to him, healing him and stopping their
 * protection prayers; "This is... TRUE POWER!" shakes the room and hits everyone not behind a pillar for up to all of
 * their life points. He fights in melee, and in magic at all who stand away. The fan server's: a 1 in 5 chance a tick
 * once four are distracted, his strike ten ticks after; the pull heals 15% a player, its prayer stop and freeze 8
 * ticks; the specials take turns about every 8 to 20 swings. Ours: the specials every 20 to 32 ticks he fights, in
 * turn; the pull stops all prayers for 10 ticks.
 */
class YkLagor(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(14392)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14525), Bosses.gfx(2754), Bosses.gfx(2755), Bosses.shot(2733)),
    )
    val mages = ArrayList<DungeonMonster>()
    var channelling = true; private set
    private var countdown = 0
    private var special = 0; private var specialTick = 0; private var pullNext = true
    private val noPrayer = HashMap<Player, Int>()

    override fun spawned() {
        npc.isWalks = false; npc.setNeverWalks(true)
        val id = Monsters.pick("Mysterious mage", dungeon.monsterLevel) ?: return
        for ((x, y) in MAGES) mages += DungeonMonster(id, dungeon.map.tile(npc.room, x, y), dungeon, npc.room).also {
            it.init(); it.setAggressive(false); it.isWalks = false; it.setNeverWalks(true)
        }
    }

    fun distracted() = mages.count { !it.isActive || it.skills.lifepoints <= 0 || it.inCombat() }

    override fun hit(state: BattleState) { if (channelling) state.neutralizeHits() }

    override fun tick(): Boolean {
        FurnishedBosses.keepPrayersOff(noPrayer)
        val now = getWorldTicks()
        if (channelling) {
            stopFighting()
            if (countdown > 0) { if (--countdown == 0) myTurn(); return true }
            if (distracted() >= 4 && RandomFunction.random(5) == 0) {
                animate(npc, Bosses.anim(14443)); npc.graphics(Graphics(166)); npc.sendChat("MY TURN!")
                countdown = 10
                return true
            }
            if (now % 4 == 0) { animate(npc, Bosses.anim(14442)); npc.graphics(Graphics(165)) }
            for (m in mages) if (m.isActive && !m.inCombat() && now % 5 == 0) {
                animate(m, Animation(3645)); Projectile.create(m.location, npc.location.transform(2, 2, 0), Dg.spot(2704), 39, 39, 55, 70, 0, 0).send()
            }
            if (RandomFunction.random(33) == 0) mages.filter { it.isActive && !it.inCombat() }.randomOrNull()?.sendChat(QUOTES.random())
            return true
        }
        if (special > 0) { specialStep(now - specialTick); return true }
        if (specialDue(20..32)) {
            special = if (pullNext) 1 else 2; pullNext = !pullNext; specialTick = now
            npc.sendChat(if (special == 1) "Come closer!" else "This is...")
            stopFighting()
            return true
        }
        return false
    }

    /** His strike as the channel ends: everyone, and every mage left. */
    fun myTurn() {
        channelling = false
        animate(npc, Bosses.anim(14525)); npc.graphics(Bosses.gfx(2754)); npc.sendChat("You dare steal my power?!")
        for (p in party()) {
            Projectile.create(npc, p, Dg.spot(2733), 75, 50, 20, 50, 20, 0).send()
            p.impactHandler.manualHit(npc, RandomFunction.random(max(CombatStyle.MAGIC, p) + 1), HitsplatType.NORMAL)
            p.graphics(Bosses.gfx(2755))
        }
        for (m in mages) if (m.isActive && m.skills.lifepoints > 0) { m.graphics(Bosses.gfx(2755)); m.impactHandler.manualHit(npc, m.skills.lifepoints, HitsplatType.NORMAL) }
        mages.clear()
        party().randomOrNull()?.let { npc.attack(it) }
    }

    /** Whether [p] hides behind one of the pillars. */
    fun hidden(p: Player) = PILLARS.any { (x, y) -> p.location == dungeon.map.tile(npc.room, x, y) }

    private fun specialStep(t: Int) {
        if (special == 1) when (t) {
            3 -> { animate(npc, Bosses.anim(14390)); npc.graphics(Bosses.gfx(2768)) }
            7 -> {
                var healed = false
                for (p in party()) {
                    if (hidden(p)) { sendMessage(p, "Hiding behind the pillar manages to stop Yk'Lagor from pulling you in."); continue }
                    pull(p)
                    heal(npc, npc.skills.maximumLifepoints * 15 / 100)
                    if (!healed) { npc.sendChat("There is no escape!"); healed = true }
                }
                special = 0
            }
        } else when (t) {
            2 -> { animate(npc, Bosses.anim(14384)); npc.graphics(Bosses.gfx(2776)) }
            5 -> { npc.sendChat("TRUE POWER!"); for ((x, y) in CRACKS) sendGraphics(Graphics(1551, 20, 10), dungeon.map.tile(npc.room, x, y)) }
            7 -> {
                for (p in party()) if (!hidden(p)) p.impactHandler.manualHit(npc, 1 + RandomFunction.random(p.skills.maximumLifepoints), HitsplatType.NORMAL)
                special = 0
            }
        }
    }

    fun pull(p: Player) {
        sendMessage(p, "Yk'Lagor sees you and pulls you closer, energising him.")
        p.graphics(Bosses.gfx(2767))
        val to = FurnishedBosses.free(this).minByOrNull { it.getDistance(npc.location.transform(2, 2, 0)) } ?: return
        forceMove(p, p.location, to, 0, 60, null, Dg.seq(14388)) {
            registerTimer(p, spawnTimer<Frozen>(8, true))
            sendMessage(p, "You've been injured and you cannot use protective prayers!")
            noPrayer[p] = getWorldTicks() + 10
        }
    }

    override fun died() { mages.filter { it.isActive }.forEach { poofClear(it) }; mages.clear() }

    companion object {
        val MAGES = listOf(7 to 3, 4 to 5, 3 to 8, 4 to 11, 7 to 12, 10 to 11, 11 to 8, 10 to 5)
        val PILLARS = listOf(1 to 6, 1 to 9, 14 to 9, 14 to 6)
        val CRACKS = listOf(5 to 11, 2 to 13, 10 to 11, 13 to 12, 11 to 8, 11 to 6, 13 to 4, 9 to 5, 10 to 3, 3 to 3, 4 to 9, 7 to 4, 4 to 6)
        val QUOTES = listOf("We will break you!", "You've outlived your use!", "You do not belong here.", "Your soul belongs to us!", "Mah zodas'bakh me'ah.")
    }
}

/**
 * Flesh-Spoiler Haasghenahk (wiki): magic and melee; killed, he bursts into a great eye and five flesh-spoiler spawn,
 * which must be killed again; every so often he pulses, hitting everyone in the room; whoever stands under him is
 * crushed. The fan server's: a pulse every 25 ticks for up to his max hit; the eye fights only by pulsing and crushing,
 * at full life points; the spawn at his level step. Ours: the burst five ticks after the killing blow, as theirs.
 */
class FleshSpoiler(npc: DungeonMonster) : BossFight(npc) {
    override val handler = MultiSwingHandler(
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Bosses.anim(14463)),
        SwitchAttack(CombatStyle.MELEE.swingHandler, Bosses.anim(13320)),
    )
    private val step = (Dg.id634(npc.id) ?: FIRST).let { if (it >= FIRST) it - FIRST else it - EYE }
    var eye = false; private set
    private var bursting = 0
    val spawn = ArrayList<DungeonMonster>()
    private var pulseAt = 0

    override fun spawned() { npc.transform(Dg.npc634(FIRST + step)) }

    override fun hit(state: BattleState) {
        if (bursting > 0) { state.neutralizeHits(); return }
        if (eye || state.estimatedHit + maxOf(0, state.secondaryHit) < npc.skills.lifepoints) return
        state.neutralizeHits()
        stopFighting()
        animate(npc, Bosses.anim(14467)); npc.graphics(Bosses.gfx(2765))
        bursting = 5
    }

    override fun tick(): Boolean {
        val now = getWorldTicks()
        if (pulseAt == 0) pulseAt = now + 25
        if (now >= pulseAt) {
            pulseAt = now + 25
            if (eye) animate(npc, Bosses.anim(14469))
            for (p in party()) { p.graphics(Bosses.gfx(2775)); p.impactHandler.manualHit(npc, RandomFunction.random(max(CombatStyle.MAGIC, p) + 1), HitsplatType.NORMAL) }
        }
        for (p in OccultBosses.under(this)) if (now % 4 == 0) p.impactHandler.manualHit(npc, RandomFunction.random(max(CombatStyle.MELEE, p) + 1), HitsplatType.NORMAL)
        if (bursting > 0) { if (--bursting == 0) burst(); return true }
        if (eye) { stopFighting(); return true }
        return false
    }

    /** The eye and his spawn. */
    fun burst() {
        eye = true
        npc.transform(Dg.npc634(EYE + step))
        npc.skills.lifepoints = npc.skills.maximumLifepoints
        npc.isWalks = false; npc.setNeverWalks(true)
        val centre = dungeon.map.tile(npc.room, 8, 7)
        val tiles = FurnishedBosses.free(this).filter { AbandonedBosses.near(it, centre, 6) }.shuffled().take(5)
        for (l in tiles) Projectile.create(npc.location, l, Dg.spot(2765), 150, 0, 30, 90, 40, 0).send()
        runTask(npc, 3) {
            for (l in tiles) spawn += DungeonMonster(Dg.npc634(SPAWN + step), l, dungeon, npc.room).also { it.init(); party().randomOrNull()?.let { p -> it.attack(p) } }
        }
    }

    override fun died() { spawn.filter { it.isActive }.forEach { poofClear(it) }; spawn.clear() }

    companion object { const val FIRST = 11925; const val EYE = 11895; const val SPAWN = 11910 }
}

/** The Occult boss rooms' own locs: the runebound behemoth's crystals, the gravecreeper's lit tombs. */
class OccultBossListeners : InteractionListener {
    override fun defineListeners() {
        if (Dg.locs.isEmpty()) return
        fun <T : BossFight> fight(p: Player, kind: Class<T>): T? = Dungeon.of(p)?.bossMonster?.fight?.takeIf { kind.isInstance(it) }?.let { kind.cast(it) }
        on(Dg.locs(RuneboundBehemoth.CRYSTALS), IntType.SCENERY, "deactivate") { p, node -> fight(p, RuneboundBehemoth::class.java)?.deactivate(p, node as Scenery); true }
        on(Dg.locs(Gravecreeper.LIT_TOMBS), IntType.SCENERY, "cleanse") { p, node -> fight(p, Gravecreeper::class.java)?.cleanse(p, node as Scenery); true }
    }
}

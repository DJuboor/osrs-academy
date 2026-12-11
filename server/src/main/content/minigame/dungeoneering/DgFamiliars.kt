package content.minigame.dungeoneering

import content.data.Quests
import content.minigame.dungeoneering.Summoning.Family
import content.skill.summoning.BurdenBeast
import content.skill.summoning.Familiar
import content.skill.summoning.FamiliarSpecial
import content.skill.summoning.SummoningOrb
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.impl.Projectile
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.plugin.Initializable
import core.tools.RandomFunction
import org.rs09.consts.Sounds

/**
 * Daemonheim's familiars (Dungeoneering/Summoning, 2010-04 and 2011-08; each familiar's own page for its special): a pouch
 * infused at the start room's obelisk ([Summoning]) summons, in a dungeon and after Wolf Whistle, one of six families in
 * ten tiers. A pouch needs its level and a Summoning point a tier (2010's: the 2018 rework made points tenfold) and gives
 * the family's first summoning XP and 0.5 more a tier. Bloodragers, deathslingers and stormbringers fight beside their
 * owner and add their tier to the owner's melee, ranged or magic defence bonus; hoardstalkers forage materials of their
 * tier into as many slots; worldbearers carry 12 items and two more a tier; skinweavers make food heal 1, 2 or 3 more
 * (2011's 10, 20 and 30 life points). Each lasts its family's minutes (2010's page: 15, 20, 60 and 10). A scroll of its
 * tier casts its special for the family's special points (the later pages'): Sundering Strike, Poisonous Shot and Snaring
 * Wave hit at half again the accuracy, taking a Defence level for every 2 damage (the page's 20 life points), poisoning,
 * or snaring as Snare does; Aptitude raises every skill but the combat ones by 1; Second Wind gives back a fifth of the
 * run energy; Glimmer of Light heals. A familiar goes when its owner leaves the dungeon.
 *
 * Ours, where no page says: points don't drain while it is out (as the clay familiars); Poisonous Shot's poison (2 to 5
 * by tier); Glimmer of Light's heal (4 a tier); the forage's pace (the surface foragers'); a scroll is ten from a pouch at
 * the obelisk, as the surface's, for no XP; a familiar out with no dungeon (a login) goes.
 */
object DgFamiliars {
    /** 601's (and 634's) first familiar npc: each family 20 on, each tier 2 (the one that follows, then the one that fights). */
    const val FIRST_NPC = 11106
    const val SCROLLS_A_POUCH = 10
    /** Snare's bind (BindSpell). */
    const val SNARE_TICKS = 17

    /** A family's minutes, its first scroll (601's), special points, first summoning XP and the style it fights with. */
    data class Kind(val minutes: Int, val scroll: Int, val special: Int, val summonXp: Double, val style: CombatStyle?)

    fun kind(f: Family) = when (f) {
        Family.BLOODRAGER -> Kind(15, 18027, 20, 0.5, CombatStyle.MELEE)
        Family.STORMBRINGER -> Kind(15, 18047, 20, 0.7, CombatStyle.MAGIC)
        Family.HOARDSTALKER -> Kind(20, 18057, 31, 0.8, null)
        Family.SKINWEAVER -> Kind(10, 18077, 13, 1.0, null)
        Family.WORLDBEARER -> Kind(60, 18067, 15, 0.9, null)
        Family.DEATHSLINGER -> Kind(15, 18037, 20, 0.6, CombatStyle.RANGE)
    }

    fun npc(f: Family, t: Int) = Dg.npc(FIRST_NPC + 20 * f.ordinal + 2 * t)
    fun scroll(f: Family, t: Int) = Dg.obj(kind(f).scroll + t)
    fun level(f: Family, t: Int) = f.base + 10 * t
    fun burden(f: Family) = f == Family.WORLDBEARER || f == Family.HOARDSTALKER

    /** The family and tier of our familiar npc [id] (either form), or null. */
    fun of(id: Int): Pair<Family, Int>? = (id - Dg.npc(FIRST_NPC)).takeIf { it in 0 until 120 }?.let { Family.values()[it / 20] to it % 20 / 2 }
    fun pouchOf(id: Int): Pair<Family, Int>? = (id - Dg.obj(Summoning.POUCHES)).takeIf { it in 0 until 60 }?.let { Family.values()[it / 10] to it % 10 }
    fun of(p: Player): Pair<Family, Int>? = p.familiarManager.familiar?.takeIf { it is DgFamiliar || it is DgBurden }?.let { of(it.originalId) }

    fun ids(burdens: Boolean) = Family.values().filter { burden(it) == burdens }.flatMap { f -> (0 until 20).map { Dg.npc(FIRST_NPC + 20 * f.ordinal + it) } }.toIntArray()
    fun ticks(id: Int) = of(id)?.let { kind(it.first).minutes * 100 } ?: 1500
    fun pouch(id: Int) = of(id)?.let { (f, t) -> Dg.obj(f.pouch(t)) } ?: -1

    /** A pouch's Summon (a pouch of the familiar already out renews it, as the surface's). */
    fun summon(p: Player, pouch: Item) {
        val (f, t) = pouchOf(pouch.id) ?: return
        val need = level(f, t)
        val out = p.familiarManager.familiar
        val renew = out != null && of(p) == f to t
        when {
            Dungeon.of(p) == null -> sendMessage(p, "You can only summon this familiar in Daemonheim.")
            !isQuestComplete(p, Quests.WOLF_WHISTLE) -> sendMessage(p, "You need to complete Wolf Whistle to summon familiars.")
            out != null && !renew -> sendMessage(p, "You already have a follower.")
            getStatLevel(p, Skills.SUMMONING) < need -> sendMessage(p, "You need a Summoning level of $need to summon this familiar.")
            getDynLevel(p, Skills.SUMMONING) < t + 1 -> sendMessage(p, "You need at least ${t + 1} Summoning points to summon this familiar.")
            else -> {
                val fam: Familiar? = if (renew) null else if (burden(f)) DgBurden(p, npc(f, t)) else DgFamiliar(p, npc(f, t))
                if (fam != null && fam.spawnLocation == null) { sendMessage(p, "There isn't enough room for your familiar here."); return }
                if (!removeItem(p, Item(pouch.id, 1))) return
                p.skills.updateLevel(Skills.SUMMONING, -(t + 1), 0)
                rewardXP(p, Skills.SUMMONING, kind(f).summonXp + 0.5 * t)
                if (fam == null) { out!!.refreshTimer(); sendMessage(p, "You renew your familiar."); return }
                p.familiarManager.familiar = fam
                p.familiarManager.spawnFamiliar()
            }
        }
    }

    /** The familiar goes with its load (leaving the dungeon, or out of one). */
    fun leave(p: Player) {
        val f = p.familiarManager.familiar ?: return
        if (f !is DgFamiliar && f !is DgBurden) return
        (f as? BurdenBeast)?.container?.clear()
        f.dismiss()
    }

    /** What a bloodrager, deathslinger or stormbringer adds to its owner's defence bonus against [style]. */
    @JvmStatic
    fun defenceBonus(victim: Entity?, style: CombatStyle): Int {
        val (f, t) = (victim as? Player)?.let { of(it) } ?: return 0
        return if (kind(f).style == style) t + 1 else 0
    }

    /** What a skinweaver adds to a food's heal: 1 for tiers 1-4, 2 for 5-8, 3 for 9-10. */
    fun foodBonus(p: Player): Int {
        val (f, t) = of(p) ?: return 0
        return if (f == Family.SKINWEAVER) 1 + t / 4 else 0
    }

    /** Gorajo Fandango: a familiar's own attack hurt the floor's boss. */
    fun hit(npc: DungeonMonster, state: BattleState) {
        if (!npc.boss || state.estimatedHit <= 0) return
        val fam = state.attacker as? Familiar ?: return
        if (fam is DgFamiliar) DaemonheimTasks.complete(fam.owner, DaemonheimTasks.Task.GORAJO_FANDANGO)
    }

    fun tick(f: Familiar) {
        if (Dungeon.of(f.owner) == null) { leave(f.owner); return }
        if (f.isInvisible || f.properties.combatPulse.isAttacking || !f.isCombatFamiliar || f.isBurdenBeast) return
        // dungeons are single-way, where Familiar joins no fight: the owner's opponent, as the clay familiars'
        val foe = SummoningOrb.opponent(f.owner, f) ?: return
        f.properties.combatPulse.attack(foe)
    }

    /** Familiar.executeSpecialMove with the family's scroll of its tier. */
    fun cast(f: Familiar, special: FamiliarSpecial, move: (FamiliarSpecial) -> Boolean): Boolean {
        if (special.node === f) return false
        val (fam, t) = of(f.originalId) ?: return false
        val owner = f.owner
        val cost = RewardEffects.familiarCost(owner, kind(fam).special, f.isCombatFamiliar)
        val scroll = scroll(fam, t)
        when {
            cost > f.specialPoints -> sendMessage(owner, "Your familiar does not have enough special move points left.")
            !inInventory(owner, scroll) -> sendMessage(owner, "You do not have enough scrolls left to do this special move.")
            owner.location.getDistance(f.location) > 15 -> sendMessage(owner, "Your familiar is too far away to use that scroll, or it cannot see you.")
            move(special) -> {
                f.setAttribute("special-delay", GameWorld.ticks + 3)
                removeItem(owner, Item(scroll, 1))
                playAudio(owner, Sounds.SPELL_4161)
                f.visualizeSpecialMove()
                if (!owner.getAttribute(Familiar.INFINITE_SPECIAL_MOVE_ATTRIBUTE, false)) f.updateSpecialPoints(cost)
            }
        }
        return true
    }

    fun special(f: Familiar, special: FamiliarSpecial): Boolean {
        val (fam, t) = of(f.originalId) ?: return false
        val owner = f.owner
        when (fam) {
            Family.BLOODRAGER, Family.DEATHSLINGER, Family.STORMBRINGER -> {
                val target = (special.node as? Entity)?.takeIf { it !== owner } ?: SummoningOrb.opponent(owner, f)
                if (target == null) { sendMessage(owner, "Your familiar has nothing to attack."); return false }
                if (!f.canCombatSpecial(target)) return false
                strike(f, fam, t, target)
            }
            Family.HOARDSTALKER -> for (s in 0 until Skills.NUM_SKILLS) {
                if (s in COMBAT_SKILLS) continue
                val base = getStatLevel(owner, s)
                if (getDynLevel(owner, s) <= base) owner.skills.setLevel(s, base + 1)
            }
            Family.WORLDBEARER -> {
                if (owner.settings.runEnergy >= 100) { sendMessage(owner, "You already have full run energy."); return false }
                owner.settings.updateRunEnergy(-20.0)
            }
            Family.SKINWEAVER -> {
                if (owner.skills.lifepoints >= owner.skills.maximumLifepoints) { sendMessage(owner, "You already have full hitpoints."); return false }
                heal(owner, 4 * (t + 1))
            }
        }
        return true
    }

    private val COMBAT_SKILLS = setOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.HITPOINTS, Skills.RANGE, Skills.PRAYER, Skills.MAGIC, Skills.SUMMONING)

    /** A combat special: half again the accuracy, its own max hit, and the family's effect where it lands. */
    private fun strike(f: Familiar, fam: Family, t: Int, target: Entity) {
        val style = kind(fam).style!!
        val handler = style.swingHandler
        val landed = handler.isAccurateImpact(f, target, style, 1.5, 1.0)
        val hit = if (landed) CombatSwingHandler.rollHit(handler.calculateHit(f, target, 1.0)) else 0
        f.faceTemporary(target, 2)
        f.animate(f.properties.attackAnimation)
        val projectile = f.definition.getConfiguration("projectile", -1)
        if (projectile > 0) (if (style == CombatStyle.RANGE) Projectile.ranged(f, target, projectile, 40, 36, 41, 5) else Projectile.magic(f, target, projectile, 40, 36, 51, 10)).send()
        f.properties.combatPulse.setNextAttack(4)
        target.impactHandler.manualHit(f.owner, hit, ImpactHandler.HitsplatType.NORMAL, if (style == CombatStyle.MELEE) 1 else 2)
        if (!landed) return
        when (fam) {
            Family.BLOODRAGER -> if (hit >= 2) target.skills.updateLevel(Skills.DEFENCE, -(hit / 2), 0)
            Family.DEATHSLINGER -> if (hit > 0) applyPoison(target, f.owner, 10 + 5 * (t / 3))
            else -> { target.walkingQueue.reset(); target.locks.lockMovement(SNARE_TICKS) }
        }
    }

    /** A hoardstalker's forage: a material of its tier (ore, hide, branches, herb or raw fish). */
    fun forage(t: Int): Item = Item(Dg.obj(listOf(Family.BLOODRAGER.tertiary, Family.HOARDSTALKER.tertiary, Family.DEATHSLINGER.tertiary,
        Family.STORMBRINGER.tertiary, Provisions.RAW_FISH).random() + 2 * t))
}

/** A bloodrager, deathslinger, stormbringer or skinweaver ([DgFamiliars]). */
@Initializable
class DgFamiliar @JvmOverloads constructor(owner: Player? = null, id: Int = DgFamiliars.npc(Family.BLOODRAGER, 0)) :
    Familiar(owner, id, DgFamiliars.ticks(id), DgFamiliars.pouch(id), 0, WeaponInterface.STYLE_AGGRESSIVE) {
    override fun construct(owner: Player, id: Int): Familiar = DgFamiliar(owner, id)
    override fun getIds(): IntArray = DgFamiliars.ids(burdens = false)
    override fun specialMove(special: FamiliarSpecial): Boolean = DgFamiliars.special(this, special)
    override fun executeSpecialMove(special: FamiliarSpecial): Boolean = DgFamiliars.cast(this, special, ::specialMove)
    override fun handleFamiliarTick() = DgFamiliars.tick(this)
}

/** A worldbearer (12 items and two more a tier) or a hoardstalker (as many slots as its tier, foraging) ([DgFamiliars]). */
@Initializable
class DgBurden @JvmOverloads constructor(owner: Player? = null, id: Int = DgFamiliars.npc(Family.WORLDBEARER, 0)) : BurdenBeast(
    owner, id, DgFamiliars.ticks(id), DgFamiliars.pouch(id), 0, DgFamiliars.of(id)!!.let { (f, t) -> if (f == Family.WORLDBEARER) 12 + 2 * t else t + 1 },
    WeaponInterface.STYLE_DEFENSIVE
) {
    private var forageAt = 0

    override fun construct(owner: Player, id: Int): Familiar = DgBurden(owner, id)
    override fun getIds(): IntArray = DgFamiliars.ids(burdens = true)
    override fun specialMove(special: FamiliarSpecial): Boolean = DgFamiliars.special(this, special)
    override fun executeSpecialMove(special: FamiliarSpecial): Boolean = DgFamiliars.cast(this, special, ::specialMove)

    /** Anything found in the dungeon but the ring and the gatestones, which stay with their owner. */
    override fun isAllowed(owner: Player, item: Item): Boolean {
        if (item.id != Dungeon.RING_OF_KINSHIP && item.id != DgSpellbook.GATESTONE && item.id != DgSpellbook.GROUP_GATESTONE) return true
        sendMessage(owner, "You can't store ${item.name.lowercase()} in this familiar.")
        return false
    }

    override fun handleFamiliarTick() {
        DgFamiliars.tick(this)
        val (f, t) = DgFamiliars.of(originalId) ?: return
        if (f != Family.HOARDSTALKER || !isActive || GameWorld.ticks < forageAt) return
        // the surface foragers' pace (Forager): a try every 100 to 440 ticks, 4 in 12 of them finding something
        if (forageAt != 0 && RandomFunction.random(12) < 4) {
            val item = DgFamiliars.forage(t)
            if (container.hasSpaceFor(item)) { container.add(item); sendMessage(owner, "Your familiar has produced an item.") }
        }
        forageAt = GameWorld.ticks + RandomFunction.random(100, 440)
    }
}

class DgFamiliarListeners : InteractionListener {
    override fun defineListeners() {
        on((0 until 60).map { Dg.obj(Summoning.POUCHES + it) }.toIntArray(), IntType.ITEM, "summon") { p, node ->
            DgFamiliars.summon(p, node as Item); true
        }
    }
}

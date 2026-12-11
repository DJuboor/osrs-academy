package content.skill.prayer

import core.api.*
import core.game.event.PrayerActivatedEvent
import core.game.event.PrayerDeactivatedEvent
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.player.link.prayer.PrayerType.*
import core.game.node.entity.skill.Skills
import core.game.world.GameWorld
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction

/**
 * The Ancient Curses (RuneScape, 3 December 2009, The Temple at Senntisten's reward): a second prayer book of twenty
 * curses, levels 50 to 95. Effects, levels, drains and which curses go together are the RuneScape Wiki's of February
 * to May 2010 (before the Constitution update, so in our hitpoints, not life points); where the wiki gives no number
 * the choice is said here.
 *
 * - The book is [VARP_BOOK] bit 0, saved; switching turns every prayer off. The Altar of Zaros switches to the curses
 *   once the quest is done and the hymnal read ([canCurse]); any altar offers the way back (PrayerAltarListener).
 * - A curse's on/off is a bit of [VARP_ACTIVE] (bit = its place in the book), which the academy client lights.
 * - Deflect curses protect exactly as the protection prayers (Prayer.get answers for the prayer, so every boss and
 *   seat sees them so; 40% of a player's hit gets through, the Knowledge Base's number) and, 40% of the time (no
 *   source gives the chance: our call), send back a tenth of the hit as it would have been unprotected (whole
 *   hitpoints, so hits under 10 send nothing, as the wiki says).
 * - Saps and leeches roll on each of their owner's hits (one chance in four each: our call, which matches the wiki's
 *   "two to three minutes of fighting" to reach a leech's cap). A sap's first drain is 10% and each after adds 1% up to
 *   20%; a leech's first is a 5% boost and a 10% drain, each after 1% more of both, up to 10% and 25%. On a player the
 *   drains are stat adjustments (shown on the curses' stat bar, [VARP_ADJUST]); on a monster they lower its levels and
 *   its levels restore as any drain's. Sap Spirit and Leech Special Attack take 10% special energy, Leech Energy 10%
 *   run energy, from players only. A player's adjustments ease back 1% every 10 ticks once nothing renews them (our
 *   call), and a leech's boost goes when the leech is turned off.
 * - Turmoil: Attack and Defence +15%, Strength +23%, plus 15% (Strength 10%) of the opponent's level, the opponent's
 *   level counted no higher than one's own (which gives the wiki's observed caps of about 30%).
 * - Soul Split heals a fifth of each hit and takes a fifth of it from a player's prayer points.
 * - Wrath, on death: up to a quarter of the Prayer level to whoever is within 2 tiles (the killer only, outside
 *   multi-way combat; other players only where they could be fought).
 * - Berserker: boosted combat stats fall 15% slower.
 */
object AncientCurses {
    const val VARP_BOOK = 3600
    const val VARP_ACTIVE = 3601
    /** Attack, Strength, Defence in bytes 0-2 of the first, Ranged and Magic of the second: percent + 128. */
    val VARP_ADJUST = intArrayOf(3602, 3603)
    const val BOOK_CURSES = 1
    const val STATS_HIDDEN = 2
    const val BUTTON_STATS = 181 // the academy client's "Show/Hide stat adjustments" bar

    /** The stat bar's order. */
    val STATS = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)

    private val SAPS = listOf(SAP_WARRIOR, SAP_RANGER, SAP_MAGE, SAP_SPIRIT)
    private val LEECHES = listOf(LEECH_ATTACK, LEECH_RANGED, LEECH_MAGIC, LEECH_DEFENCE, LEECH_STRENGTH, LEECH_ENERGY, LEECH_SPECIAL_ATTACK)
    private val DEFLECTS = listOf(DEFLECT_MAGIC, DEFLECT_MISSILES, DEFLECT_MELEE)
    private val OVERHEADS = DEFLECTS + listOf(WRATH, SOUL_SPLIT)

    /** What each sap drains; a leech takes and gives its one stat. */
    private fun sapped(t: PrayerType) = when (t) {
        SAP_WARRIOR -> intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)
        SAP_RANGER -> intArrayOf(Skills.RANGE, Skills.DEFENCE)
        SAP_MAGE -> intArrayOf(Skills.MAGIC, Skills.DEFENCE)
        else -> IntArray(0)
    }
    private fun leeched(t: PrayerType) = when (t) {
        LEECH_ATTACK -> Skills.ATTACK
        LEECH_RANGED -> Skills.RANGE
        LEECH_MAGIC -> Skills.MAGIC
        LEECH_DEFENCE -> Skills.DEFENCE
        LEECH_STRENGTH -> Skills.STRENGTH
        else -> -1
    }

    const val CHANCE = 4 // one hit in four sets a sap or leech off
    const val DEFLECT_PERCENT = 40

    @JvmStatic fun isCursing(player: Player) = getVarp(player, VARP_BOOK) and BOOK_CURSES != 0

    /**
     * [type], a standard prayer, as the open book has it: on the curses, a protection prayer is its Deflect, a melee
     * boost Turmoil (Leech Strength below 95 Prayer), a ranged one Leech Ranged and a magic one Leech Magic; on the
     * standard book, or for a curse, [type] itself. The RL seats choose from the standard book they were trained on,
     * and only the open book's prayers turn on: on the curses every prayer they chose would do nothing.
     */
    @JvmStatic fun inOpenBook(player: Player, type: PrayerType): PrayerType {
        if (type.isCurse || !isCursing(player)) return type
        return when (type) {
            PROTECT_FROM_MAGIC -> DEFLECT_MAGIC
            PROTECT_FROM_MISSILES -> DEFLECT_MISSILES
            PROTECT_FROM_MELEE -> DEFLECT_MELEE
            PROTECT_FROM_SUMMONING -> DEFLECT_SUMMONING
            PIETY, CHIVALRY, ULTIMATE_STRENGTH, SUPERHUMAN_STRENGTH, BURST_OF_STRENGTH ->
                if (player.skills.getStaticLevel(Skills.PRAYER) >= TURMOIL.level) TURMOIL else LEECH_STRENGTH
            EAGLE_EYE, HAWK_EYE, SHARP_EYE, RIGOR -> LEECH_RANGED
            MYSTIC_MIGHT, MYSTIC_LORE, MYSTIC_WILL, AUGURY -> LEECH_MAGIC
            else -> type
        }
    }

    /** The Temple at Senntisten done and the hymnal read: the Altar of Zaros will give the curses. */
    @JvmStatic
    fun canCurse(player: Player) = getAttribute(player, ATTR_HYMNAL, false)

    const val ATTR_HYMNAL = "/save:curses:hymnal"

    /** Changes book: every prayer goes off first, and the client redraws the tab. */
    fun setBook(player: Player, curses: Boolean) {
        player.prayer.reset()
        val flags = getVarp(player, VARP_BOOK)
        setVarp(player, VARP_BOOK, if (curses) flags or BOOK_CURSES else flags and BOOK_CURSES.inv(), true)
        state(player).clear(); sendAdjustments(player)
    }

    /** Praying at any altar while cursing: the choice of going back (the hymnal: "praying at any altar will give you
     *  an option of returning to your tired old prayers"). */
    fun offerReturn(player: Player) {
        sendDialogueOptions(player, "Return to your standard prayers?", "Yes, return to my standard prayers.", "No, keep the Ancient Curses.")
        addDialogueAction(player) { p, button ->
            if (button == 2) {
                setBook(p, false)
                animate(p, CurseIds.ANIM_TO_PRAYERS)
                sendMessage(p, "You return to your standard prayers.")
            }
        }
    }

    /**
     * The Altar of Zaros (The Temple at Senntisten's temple and the house's Zarosian altar): prayer points restored to
     * 15% over the Prayer level (the wiki's), and for one who may, the curses in place of the prayers.
     * [boost]: the temple's own altar boosts; the house's restores as a gilded altar does, to the level.
     */
    fun prayAtZaros(player: Player, boost: Boolean) {
        recharge(player, boost)
        if (!canCurse(player)) return
        if (!isCursing(player)) {
            setBook(player, true)
            animate(player, CurseIds.ANIM_TO_CURSES)
            sendMessage(player, "The Ancient Curses fill your mind, replacing your prayers.")
        } else offerReturn(player)
    }

    /** Praying at a Zarosian altar: the points back, to 15% over the level at the temple's ([boost]). */
    fun recharge(player: Player, boost: Boolean) {
        val level = player.skills.getStaticLevel(Skills.PRAYER)
        val target = if (boost) level + level * 15 / 100 else level
        lock(player, 3)
        animate(player, 645)
        if (player.skills.prayerPoints < target) {
            playAudio(player, org.rs09.consts.Sounds.PRAYER_RECHARGE_2674)
            setTempLevel(player, Skills.PRAYER, target)
            sendMessage(player, "You recharge your prayer points.")
        }
    }

    fun toggleStatBar(player: Player) {
        setVarp(player, VARP_BOOK, getVarp(player, VARP_BOOK) xor STATS_HIDDEN, true)
    }

    // ---- turning curses on and off

    @JvmStatic
    fun toggle(player: Player, type: PrayerType, on: Boolean): Boolean {
        val active = player.prayer.active
        if (on) {
            for (other in active.toList()) if (other.isCurse && conflicts(other, type)) toggle(player, other, false)
            active.add(type)
            when (type) {
                CURSE_PROTECT_ITEM -> player.visualize(Animation(CurseIds.ANIM_PROTECT_ITEM), Graphics(CurseIds.GFX_PROTECT_ITEM))
                BERSERKER -> player.visualize(Animation(CurseIds.ANIM_BERSERKER), Graphics(CurseIds.GFX_BERSERKER))
                TURMOIL -> player.visualize(Animation(CurseIds.ANIM_TURMOIL), Graphics(CurseIds.GFX_TURMOIL))
                else -> {}
            }
            player.dispatch(PrayerActivatedEvent(type))
        } else {
            active.remove(type)
            val s = state(player)
            val stat = leeched(type)
            if (stat >= 0) s.boost[stat] = 0
            if (active.isEmpty()) QuickPrayers.prayersOff(player)
            playAudio(player, org.rs09.consts.Sounds.CANCEL_PRAYER_2663)
            player.dispatch(PrayerDeactivatedEvent(type))
        }
        sendActive(player)
        sendAdjustments(player)
        updateHeadIcon(player)
        return true
    }

    /**
     * Whether turning on [type] turns [other] off (the wiki's table): saps go together, and leeches together, but no sap
     * with a leech, and neither with Turmoil; one of the deflects, Wrath and Soul Split; Deflect Summoning goes with
     * a deflect but not with Wrath or Soul Split; Protect Item and Berserker go with anything.
     */
    fun conflicts(other: PrayerType, type: PrayerType): Boolean {
        if (other == type) return false
        fun drainer(t: PrayerType) = t in SAPS || t in LEECHES
        if (type == TURMOIL && drainer(other) || other == TURMOIL && drainer(type)) return true
        if (type in SAPS && other in LEECHES || type in LEECHES && other in SAPS) return true
        if (type in OVERHEADS && other in OVERHEADS) return true
        val notWithSummoning = listOf(WRATH, SOUL_SPLIT)
        if (type == DEFLECT_SUMMONING && other in notWithSummoning || other == DEFLECT_SUMMONING && type in notWithSummoning) return true
        return false
    }

    private fun sendActive(player: Player) {
        var mask = 0
        for (t in player.prayer.active) if (t.isCurse) mask = mask or (1 shl t.curseIndex())
        setVarp(player, VARP_ACTIVE, mask)
    }

    /** Prayer.reset: every light off, the leeches' boosts gone (drains others put on this player stay to ease off). */
    @JvmStatic
    fun prayersOff(player: Player) {
        if (getVarp(player, VARP_ACTIVE) != 0) setVarp(player, VARP_ACTIVE, 0)
        val s = player.getAttribute<CurseState>(ATTR_STATE) ?: return
        s.boost.fill(0)
        sendAdjustments(player)
    }

    /** The overhead: the 575 cache's frames 12-20 of headicons_prayer (12 melee, 13 magic, 14 missiles, 15 summoning,
     *  16-18 summoning with melee, missiles, magic; 19 Wrath, 20 Soul Split). */
    fun updateHeadIcon(player: Player) {
        val a = player.prayer.active
        val summoning = DEFLECT_SUMMONING in a
        val icon = when {
            DEFLECT_MELEE in a -> if (summoning) 16 else 12
            DEFLECT_MISSILES in a -> if (summoning) 17 else 14
            DEFLECT_MAGIC in a -> if (summoning) 18 else 13
            summoning -> 15
            WRATH in a -> 19
            SOUL_SPLIT in a -> 20
            else -> -1
        }
        if (player.appearance.headIcon != icon) {
            player.appearance.headIcon = icon
            player.appearance.sync()
        }
    }

    // ---- stat adjustments

    const val ATTR_STATE = "curses:state"

    /** One entity's adjustments, in whole percent: [boost] from its own leeches, [drain] put on it by others' curses
     *  (keyed by the curse and stat, so the three saps' Defence drains add up). [renewed]: the tick each last changed. */
    class CurseState {
        val boost = IntArray(Skills.SKILL_NAME.size)
        val drain = HashMap<Long, Int>()
        val renewed = HashMap<Long, Int>()
        fun drained(stat: Int) = drain.entries.filter { (it.key and 0xff).toInt() == stat }.sumOf { it.value }.coerceAtMost(90)
        fun clear() { boost.fill(0); drain.clear(); renewed.clear() }
    }

    private fun key(curse: PrayerType, stat: Int) = (curse.ordinal.toLong() shl 8) or stat.toLong()

    fun state(e: Entity): CurseState = e.getAttribute(ATTR_STATE) ?: CurseState().also { e.setAttribute(ATTR_STATE, it) }

    /** Prayer.getSkillBonus's share: Turmoil, this player's leech boosts, and the drains on it, as a fraction. */
    @JvmStatic
    fun skillBonus(player: Player, stat: Int): Double {
        var bonus = 0.0
        if (player.prayer.active.contains(TURMOIL)) bonus += turmoil(player, stat)
        val s = player.getAttribute<CurseState>(ATTR_STATE) ?: return bonus
        return bonus + (s.boost[stat] - s.drained(stat)) / 100.0
    }

    private fun turmoil(player: Player, stat: Int): Double {
        val (base, share) = when (stat) {
            Skills.ATTACK -> 0.15 to 0.15
            Skills.STRENGTH -> 0.23 to 0.10
            Skills.DEFENCE -> 0.15 to 0.15
            else -> return 0.0
        }
        val opponent = player.properties.combatPulse.getVictim() ?: player.getAttribute<Entity>("curses:attacker")
        val own = player.skills.getStaticLevel(stat).coerceAtLeast(1)
        val theirs = opponent?.let { if (it is Player) it.skills.getStaticLevel(stat) else it.skills.getLevel(stat) } ?: 0
        return base + share * theirs.coerceAtMost(own) / own
    }

    /** Each percent as the stat bar shows it: Turmoil's and the leeches' boosts minus drains (Turmoil's showed none). */
    fun adjustment(player: Player, stat: Int): Int {
        val t = if (player.prayer.active.contains(TURMOIL)) (turmoil(player, stat) * 100 + 1e-9).toInt() else 0
        val s = player.getAttribute<CurseState>(ATTR_STATE) ?: return t
        return t + s.boost[stat] - s.drained(stat)
    }

    fun sendAdjustments(player: Player) {
        val v = STATS.map { (adjustment(player, it) + 128).coerceIn(0, 255) }
        val a = v[0] or (v[1] shl 8) or (v[2] shl 16)
        val b = v[3] or (v[4] shl 8)
        if (getVarp(player, VARP_ADJUST[0]) != a) setVarp(player, VARP_ADJUST[0], a)
        if (getVarp(player, VARP_ADJUST[1]) != b) setVarp(player, VARP_ADJUST[1], b)
    }

    /** Every tick from Prayer.tick: drains on this player ease back 1% each 10 ticks once nothing renews them; Turmoil's
     *  share follows the opponent. */
    @JvmStatic
    fun tick(player: Player) {
        if (player.prayer.active.contains(TURMOIL)) sendAdjustments(player) // sends only what changed
        val s = player.getAttribute<CurseState>(ATTR_STATE) ?: return
        if (s.drain.isEmpty()) return
        val now = GameWorld.ticks
        var changed = false
        for (k in s.drain.keys.toList()) {
            if (now - (s.renewed[k] ?: 0) < 10) continue
            val left = s.drain.getValue(k) - 1
            if (left <= 0) { s.drain.remove(k); s.renewed.remove(k) } else { s.drain[k] = left; s.renewed[k] = now }
            changed = true
        }
        if (changed) sendAdjustments(player)
    }

    // ---- combat

    /** CombatSwingHandler.adjustBattleState, the attacker a player: Soul Split, then each sap and leech's roll. */
    @JvmStatic
    fun onHit(attacker: Player, victim: Entity, hit: Int) {
        val active = attacker.prayer.active
        if (active.none { it.isCurse }) return
        if (victim is Player) victim.setAttribute("curses:attacker", attacker)
        if (SOUL_SPLIT in active && hit > 0) soulSplit(attacker, victim, hit)
        var shown = false
        for (t in active.toList()) {
            if (t !in SAPS && t !in LEECHES) continue
            if (RandomFunction.random(CHANCE) != 0) continue
            if (curse(attacker, victim, t, !shown)) shown = true
        }
    }

    /** One sap or leech landing; false when it had nothing to take (a monster's special or run energy). */
    private fun curse(attacker: Player, victim: Entity, t: PrayerType, show: Boolean): Boolean {
        val leech = t in LEECHES
        when (t) {
            SAP_SPIRIT, LEECH_SPECIAL_ATTACK -> {
                if (victim !is Player || victim.settings.specialEnergy <= 0) return false
                val taken = minOf(10, victim.settings.specialEnergy)
                victim.settings.specialEnergy = victim.settings.specialEnergy - taken
                if (leech) attacker.settings.specialEnergy = minOf(100, attacker.settings.specialEnergy + taken)
            }
            LEECH_ENERGY -> {
                if (victim !is Player || victim.settings.runEnergy <= 0) return false
                val taken = minOf(10.0, victim.settings.runEnergy)
                victim.settings.updateRunEnergy(taken)
                attacker.settings.updateRunEnergy(-taken)
            }
            else -> {
                val stats = if (leech) intArrayOf(leeched(t)) else sapped(t)
                val (first, cap) = if (leech) 10 to 25 else 10 to 20
                for (stat in stats) drain(victim, t, stat, first, cap)
                if (leech) {
                    val s = state(attacker)
                    val stat = stats[0]
                    s.boost[stat] = if (s.boost[stat] == 0) 5 else minOf(10, s.boost[stat] + 1)
                    sendAdjustments(attacker)
                }
            }
        }
        if (show) visualize(attacker, victim, t)
        return true
    }

    private fun drain(victim: Entity, t: PrayerType, stat: Int, first: Int, cap: Int) {
        val s = state(victim)
        val k = key(t, stat)
        val now = (s.drain[k]?.let { minOf(cap, it + 1) } ?: first)
        s.drain[k] = now
        s.renewed[k] = GameWorld.ticks
        if (victim is Player) {
            sendAdjustments(victim)
        } else {
            // a monster's levels drop to the total drained, and restore as any drain does
            val floor = victim.skills.getStaticLevel(stat) * (100 - s.drained(stat)) / 100
            val dyn = victim.skills.getLevel(stat)
            if (dyn > floor) victim.skills.updateLevel(stat, floor - dyn, floor)
        }
    }

    private fun visualize(attacker: Player, victim: Entity, t: PrayerType) {
        val gfx = CurseIds.drainGfx(t) ?: return
        attacker.visualize(Animation(if (t in LEECHES) CurseIds.ANIM_LEECH else CurseIds.ANIM_SAP), gfx.cast?.let { Graphics(it) })
        if (t in LEECHES) Projectile.create(victim, attacker, gfx.projectile, 35, 35, 25, 40).send() // a leech draws from the target
        else Projectile.create(attacker, victim, gfx.projectile, 35, 35, 25, 40).send()
        victim.graphics(Graphics(gfx.hit, 0, 50))
    }

    private fun soulSplit(attacker: Player, victim: Entity, hit: Int) {
        val share = hit / 5
        Projectile.create(attacker, victim, CurseIds.GFX_SOUL_SPLIT_PROJECTILE, 11, 11, 25, 40).send()
        if (share <= 0) return
        attacker.skills.heal(share)
        if (victim is Player) victim.skills.decrementPrayerPoints(share.toDouble())
        attacker.graphics(Graphics(CurseIds.GFX_SOUL_SPLIT_HEAL, 0, 50))
    }

    /** Entity.getFormattedHit, the victim's protection blocking [hit] of [style]: a Deflect curse may send some back. */
    @JvmStatic
    fun deflect(victim: Player, attacker: Entity, style: CombatStyle, hit: Int) {
        val curse = when (style) {
            CombatStyle.MELEE -> DEFLECT_MELEE
            CombatStyle.RANGE -> DEFLECT_MISSILES
            CombatStyle.MAGIC -> DEFLECT_MAGIC
        }
        if (curse !in victim.prayer.active || attacker == victim) return
        if (RandomFunction.random(100) >= DEFLECT_PERCENT) return
        val back = hit / 10
        victim.visualize(Animation(CurseIds.ANIM_DEFLECT), Graphics(CurseIds.deflectGfx(style)))
        if (back > 0 && attacker.skills.lifepoints > 0) attacker.impactHandler.manualHit(victim, back, HitsplatType.NORMAL, 1)
    }

    /** Player.commenceDeath with Wrath on. */
    @JvmStatic
    fun wrath(player: Player, killer: Entity?) {
        val l = player.location
        player.graphics(Graphics(CurseIds.GFX_WRATH))
        for (x in -2..2) for (y in -2..2) {
            if (maxOf(Math.abs(x), Math.abs(y)) != 2) continue
            Projectile.create(l, l.transform(x, y, 0), CurseIds.GFX_WRATH_PROJECTILE, 0, 0, 10, 20, 0, 11).send()
        }
        val max = player.skills.getStaticLevel(Skills.PRAYER) / 4
        if (max <= 0) return
        fun strike(e: Entity) {
            e.impactHandler.manualHit(player, 1 + RandomFunction.random(max), HitsplatType.NORMAL, 1)
            e.graphics(Graphics(CurseIds.GFX_WRATH_HIT))
        }
        if (killer != null && killer != player && killer.location.withinDistance(l, 2)) strike(killer)
        if (!player.properties.isMultiZone) return
        val near: List<Entity> = if (killer is NPC) RegionManager.getLocalNPCs(l, 2) else RegionManager.getLocalPlayers(l, 2)
        for (e in near) {
            if (e == player || e == killer) continue
            if (e.isAttackable(player, CombatStyle.MAGIC, false)) strike(e)
        }
    }

    /** SkillRestore: with Berserker on, a boosted combat stat takes 15% longer to fall each level. */
    @JvmStatic
    fun restoreTicks(entity: Entity, skill: Int, ticks: Int): Int {
        if (entity !is Player || BERSERKER !in entity.prayer.active) return ticks
        if (skill !in STATS) return ticks
        if (entity.skills.getLevel(skill) <= entity.skills.getStaticLevel(skill)) return ticks
        return ticks * 115 / 100
    }
}

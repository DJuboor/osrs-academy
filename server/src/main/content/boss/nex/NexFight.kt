package content.boss.nex

import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.ArmourBlockAudio
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.combat.MagicSwingHandler
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Pernix isn't in OSRS's cache, so the zaryte crossbow and vambraces
 *   fill the ranged slot. OSRS's nihil horn needs an Armadyl crossbow that 530 lacks, so Nex drops the zaryte
 *   crossbow in the horn's slot; nihil shards are not dropped (their only use is that recipe). Virtus (2011 table)
 *   added at torva's weight.
 * - Template items for handlers/worn data: rune full helm 1163, Bandos chestplate/tassets, Ahrim's 4708/4712/4714,
 *   rune crossbow 9185, black d'hide vamb 2491, Armadyl hilt/godsword, dusty key 1590, letter 4204, clockwork cat
 *   7771; mages and spirits stand on Man's (npc 1) render anim.
 * - 530 gfx used for spells: smoke 391/390, blood 374/377, ice 368/369, shadow impact 383; AGS spec anim 7074 + gfx
 *   1222; ZCB bolt projectile 27; altar anim 645.
 * - Prison tiles (NexIds): arrival 2883,5232; Ashuelot door 2885,5230 and safe room 2903,5217; barrier 2907,5214;
 *   Nex 2922,5214; mages NW 2915,5223 / NE 2931,5222 / SE 2932,5207 / SW 2916,5209; altar 2931,5213; altar exit
 *   2892,5216.
 * - Darkness overlay: interface 96 (DarkZone's).
 * - Loot eligibility threshold 170 damage (a twentieth); OSRS's exact minimum not known.
 * - Elite clue tertiary not added: 530 has no elite clue. Dragon bolts (unf) replaced by runite bolts 9144 (530 has
 *   no dragon bolts).
 */

/**
 * Nex's fight (OSRS's, the Nex/Strategies page and her transcript's lines): five phases, smoke, shadow, blood, ice and
 * Zaros; each of the first four ends at a fifth of her 3400 hitpoints, when its mage in the chamber's corner turns
 * vulnerable and must die before Nex can be hurt further. Nex attacks every 4 ticks: melee (up to 30, three swings) at a
 * target beside her, else the phase's spell, and in turn the phase's specials:
 * - smoke: Smoke Rush on everyone (poison), Choke (the virus: coughs drain prayer and a stat and spread to neighbours),
 *   Drag (pulled to her, stunned, prayers off), No Escape (a dash down an aisle, up to 50 to everyone on it);
 * - shadow: shadow shots on everyone, harder the nearer; Shadow Smash (shadows under everyone, up to 50 after 3 ticks on
 *   whoever stayed); Embrace Darkness (darkness, and pure shadow on anyone who stays beside her);
 * - blood: Blood Barrage on one with a 3x3 splash that heals her; Blood Siphon (reavers, and 8 ticks of every hit healing
 *   her); Blood Sacrifice (a marked player must get 7 tiles away or take up to 50 through prayer);
 * - ice: Ice Barrage on everyone (freezes those not praying magic); Containment (icicles round her, up to 60, prayers off);
 *   Ice Prison (the target frozen in, up to 75 when it shatters);
 * - Zaros: healed 500, Turmoil (harder hits, stat drains), Soul Split, Deflect Melee and none in turn every four attacks,
 *   and Wrath on death (up to 50 around her 3 ticks after).
 * Loot goes to everyone who did a twentieth of her hitpoints, unique chance by share (OSRS's 1/43 a kill, the MVP's 10% more).
 */
object NexFight {
    enum class Phase(val mage: Int, val threshold: Int, val call: String, val aid: String) {
        SMOKE(NexIds.FUMUS, 2720, "Fill my soul with smoke!", "Fumus, don't fail me!"),
        SHADOW(NexIds.UMBRA, 2040, "Darken my shadow!", "Umbra, don't fail me!"),
        BLOOD(NexIds.CRUOR, 1360, "Flood my lungs with blood!", "Cruor, don't fail me!"),
        ICE(NexIds.GLACIES, 680, "Infuse me with the power of ice!", "Glacies, don't fail me!"),
        ZAROS(-1, 0, "NOW, THE POWER OF ZAROS!", ""),
    }

    enum class Curse { SOUL_SPLIT, DEFLECT_MELEE, NONE }

    var nex: NPC? = null; private set
    val mages = HashMap<Int, NPC>()
    var phase = Phase.SMOKE; private set
    /** The phase's mage is vulnerable (Nex reached its threshold) and alive. */
    var shielded = false; private set
    var spawning = false; private set
    var curse = Curse.NONE; private set
    private var attacks = 0
    private var specials = 0
    var siphoning = false; private set
    private val reavers = ArrayList<NPC>()
    private val infected = HashMap<Player, Int>()
    var darkUntil = 0; private set

    @JvmStatic fun inProgress(): Boolean = nex != null

    fun chamberPlayers(): List<Player> = RegionManager.getLocalPlayers(NexIds.CENTRE, 16).filter { NexIds.CHAMBER.insideBorder(it) && it.isActive && !it.isArtificial }

    /** A player through the barrier: Nex wakes if she isn't up. */
    fun playerEntered(player: Player) {
        if (nex == null && !spawning) runTask(player, 3) { if (chamberPlayers().isNotEmpty() && nex == null && !spawning) start() }
    }

    fun playerLeft(player: Player) {
        infected.remove(player)
        if (nex != null) GameWorld.Pulser.submit(object : Pulse(10) {
            override fun pulse(): Boolean { if (chamberPlayers().isEmpty()) reset(); return true }
        })
    }

    /** Nex's arrival: "AT LAST!", each mage named and summoned to their corner, then the smoke phase. */
    fun start() {
        spawning = true
        val n = NPC(NexIds.NEX, NexIds.NEX_SPAWN)
        n.isRespawn = false
        n.isWalks = false
        n.init()
        nex = n
        phase = Phase.SMOKE; shielded = false; curse = Curse.NONE; attacks = 0; specials = 0; siphoning = false
        n.animate(Animation(NexIds.ANIM_SUMMON, Priority.HIGH))
        sendChat(n, "AT LAST!")
        val order = listOf(NexIds.FUMUS to "Fumus!", NexIds.UMBRA to "Umbra!", NexIds.CRUOR to "Cruor!", NexIds.GLACIES to "Glacies!")
        GameWorld.Pulser.submit(object : Pulse(2) {
            var i = 0
            override fun pulse(): Boolean {
                if (nex !== n) return true
                if (i < order.size) {
                    val (id, line) = order[i++]
                    sendChat(n, line)
                    face(n, NexIds.MAGE_SPOTS.getValue(id))
                    val mage = NPC(id, NexIds.MAGE_SPOTS.getValue(id))
                    mage.isRespawn = false
                    mage.isWalks = false
                    mage.init()
                    mage.graphics(Graphics(NexIds.SPOT_SUMMON))
                    mages[id] = mage
                    return false
                }
                spawning = false
                beginPhase(n, Phase.SMOKE)
                return true
            }
        })
    }

    fun reset() {
        nex?.let { if (it.isActive) it.clear() }
        nex = null
        mages.values.forEach { if (it.isActive) it.clear() }
        mages.clear()
        killReavers(heal = false)
        infected.clear()
        spawning = false; shielded = false
    }

    private fun beginPhase(n: NPC, p: Phase) {
        phase = p
        shielded = false
        specials = 0
        sendChat(n, p.call)
        when (p) {
            Phase.SMOKE -> choke(n)
            Phase.ZAROS -> {
                n.visualize(Animation(NexIds.ANIM_TURMOIL, Priority.HIGH), Graphics(NexIds.SPOT_TURMOIL))
                n.skills.heal(500)
                curse = Curse.SOUL_SPLIT
                attacks = 0
            }
            else -> Unit
        }
        if (p != Phase.BLOOD) killReavers(heal = true)
    }

    /** Called as any damage lands on Nex, with the [lifepoints] it leaves her: at the phase's threshold its mage turns vulnerable and she shields herself. */
    fun checkThreshold(n: NPC, lifepoints: Int) {
        if (phase == Phase.ZAROS || shielded) return
        if (lifepoints <= phase.threshold) {
            shielded = true
            sendChat(n, phase.aid)
            mages[phase.mage]?.let { mage -> mage.graphics(Graphics(NexIds.SPOT_SUMMON)); mage.properties.combatPulse.stop() }
        }
    }

    /** A mage's death: Nex moves on to the next phase. */
    fun mageDied(id: Int) {
        val n = nex ?: return
        mages.remove(id)
        if (id == phase.mage) beginPhase(n, Phase.values()[phase.ordinal + 1])
    }

    fun isVulnerable(mageId: Int): Boolean = nex != null && phase.mage == mageId && shielded

    // ---- attacks

    private fun adjacent(n: NPC, p: Entity): Boolean {
        val dx = max(0, max(n.location.x - p.location.x, p.location.x - (n.location.x + n.size() - 1)))
        val dy = max(0, max(n.location.y - p.location.y, p.location.y - (n.location.y + n.size() - 1)))
        return dx <= 1 && dy <= 1 && (dx + dy) > 0
    }

    private fun distance(n: NPC, p: Entity): Int = max(abs(n.centerLocation.x - p.location.x), abs(n.centerLocation.y - p.location.y))

    private fun targets(n: NPC, range: Int = 10): List<Player> = chamberPlayers().filter { distance(n, it) <= range }

    /** A hit on [p] from Nex: accuracy rolled for [style], [max] at most, cut by [protect] (0-1) behind the matching prayer. */
    fun hit(n: NPC, p: Player, max: Int, style: CombatStyle, protect: Double, delay: Int = 1, accuracy: Boolean = true): Int {
        val handler = style.swingHandler
        var dmg = if (!accuracy || handler.isAccurateImpact(n, p, style, if (phase == Phase.ZAROS) 1.2 else 1.0, 1.0))
            RandomFunction.random((if (phase == Phase.ZAROS) (max * 1.15).toInt() else max) + 1) else 0
        val prayer = when (style) { CombatStyle.MELEE -> PrayerType.PROTECT_FROM_MELEE; CombatStyle.RANGE -> PrayerType.PROTECT_FROM_MISSILES; else -> PrayerType.PROTECT_FROM_MAGIC }
        if (p.prayer.get(prayer)) dmg = (dmg * (1.0 - protect)).toInt()
        p.impactHandler.manualHit(n, dmg, HitsplatType.NORMAL, delay)
        if (delay > 0) runWorldTask(delay) { sound(p, style, dmg) } else sound(p, style, dmg)
        if (dmg > 0 && phase == Phase.ZAROS) {
            p.skills.updateLevel(listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC).random(), -1, 0) // Turmoil
            if (curse == Curse.SOUL_SPLIT) {
                Projectile.create(p, n, NexIds.SPOT_SOUL_SPLIT, 20, 40, delay * 30, 40).send()
                n.skills.heal(dmg / 4)
            }
        }
        return dmg
    }

    /** The sound of a hit of hers as it lands: a cry for one that hurts, the block of what is worn for a melee or ranged one of nothing. */
    private fun sound(p: Player, style: CombatStyle?, dmg: Int) {
        if (!p.isActive) return
        if (dmg > 0) playHurtAudio(p) else if (style == CombatStyle.MELEE || style == CombatStyle.RANGE) ArmourBlockAudio.play(p)
    }

    private fun prayersOff(p: Player) {
        for (t in listOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)) if (p.prayer.get(t)) p.prayer.toggle(t)
    }

    /** One of Nex's attacks on [target] (her swing handler's turn). */
    fun attack(n: NPC, target: Player) {
        if (spawning) return
        attacks++
        if (phase == Phase.ZAROS && attacks % 4 == 0) nextCurse(n)
        // a special every fourth attack, the phase's in turn
        if (attacks % 4 == 0 && special(n)) return
        if (phase == Phase.SMOKE && dragRoll(n)) return
        if (adjacent(n, target)) return melee(n, target)
        when (phase) {
            Phase.SMOKE -> cast(n, NexIds.ANIM_CAST, targets(n), NexIds.SMOKE_PROJ, NexIds.SMOKE_HIT, 33, 0.5) { p, d -> if (d > 0 && RandomFunction.random(4) == 0) applyPoison(p, n, 8) }
            Phase.SHADOW -> shadowShots(n)
            Phase.BLOOD -> bloodBarrage(n, target)
            Phase.ICE -> cast(n, NexIds.ANIM_CAST, targets(n), NexIds.ICE_PROJ, NexIds.ICE_HIT, 33, 0.5) { p, d ->
                if (!p.prayer.get(PrayerType.PROTECT_FROM_MAGIC) && !hasTimerActive(p, "frozen:immunity")) registerTimer(p, spawnTimer("frozen", 15, true))
                if (d > 0) p.skills.decrementPrayerPoints(d / 2.0)
            }
            Phase.ZAROS -> cast(n, NexIds.ANIM_CAST_ALT, targets(n), NexIds.SPOT_SHADOW, NexIds.SPOT_LEECH_HIT, 33, 0.5) { p, d -> if (d > 0) p.skills.decrementPrayerPoints(5.0) }
        }
    }

    private fun melee(n: NPC, target: Player) {
        n.animate(Animation(NexIds.ANIM_ATTACK, Priority.HIGH))
        val protect = if (phase == Phase.ZAROS) 0.66 else 0.8
        hit(n, target, 30, CombatStyle.MELEE, protect)
        // two follow-up swings while the target stays beside her
        GameWorld.Pulser.submit(object : Pulse(1) {
            var left = 2
            override fun pulse(): Boolean {
                if (nex !== n || !adjacent(n, target) || !target.isActive) return true
                hit(n, target, 30, CombatStyle.MELEE, protect, 0)
                return --left == 0
            }
        })
    }

    private fun cast(n: NPC, anim: Int, who: List<Player>, proj: Int, impact: Int, max: Int, protect: Double, after: (Player, Int) -> Unit) {
        n.animate(Animation(anim, Priority.HIGH))
        for (p in who) {
            Projectile.create(n, p, proj, 40, 36, 30, 60).send()
            val d = hit(n, p, max, CombatStyle.MAGIC, protect, 2)
            p.graphics(Graphics(impact, 92), 2)
            after(p, d)
        }
    }

    private fun shadowShots(n: NPC) {
        n.animate(Animation(NexIds.ANIM_CAST_ALT, Priority.HIGH))
        for (p in targets(n, 11)) {
            Projectile.create(n, p, NexIds.SPOT_SHADOW, 40, 36, 30, 60).send()
            val max = (60 * (12 - distance(n, p)) / 11).coerceIn(10, 60)
            val d = hit(n, p, max, CombatStyle.RANGE, 0.5, 2)
            if (d > 0) p.skills.decrementPrayerPoints(RandomFunction.random(1, 3).toDouble())
        }
    }

    private fun bloodBarrage(n: NPC, target: Player) {
        n.animate(Animation(NexIds.ANIM_CAST, Priority.HIGH))
        Projectile.create(n, target, NexIds.BLOOD_PROJ, 40, 36, 30, 60).send()
        for (p in chamberPlayers().filter { abs(it.location.x - target.location.x) <= 1 && abs(it.location.y - target.location.y) <= 1 }) {
            val d = hit(n, p, 33, CombatStyle.MAGIC, 0.66, 2, accuracy = p === target)
            p.graphics(Graphics(NexIds.BLOOD_HIT), 2)
            n.skills.heal(d / 4)
            if (d > 0) p.skills.decrementPrayerPoints(d / 4.0)
        }
    }

    private fun nextCurse(n: NPC) {
        curse = Curse.values()[(curse.ordinal + 1) % Curse.values().size]
        n.graphics(Graphics(if (curse == Curse.DEFLECT_MELEE) NexIds.SPOT_LEECH else NexIds.SPOT_TURMOIL))
    }

    // ---- specials

    /** The phase's next special; false if it had none to use now. */
    private fun special(n: NPC): Boolean {
        val i = specials++
        when (phase) {
            Phase.SMOKE -> if (i % 2 == 0) noEscape(n) else choke(n)
            Phase.SHADOW -> if (i % 2 == 0) shadowSmash(n) else embraceDarkness(n)
            Phase.BLOOD -> if (i % 2 == 0) bloodSiphon(n) else bloodSacrifice(n)
            Phase.ICE -> if (i % 2 == 0) containment(n) else icePrison(n)
            Phase.ZAROS -> return false
        }
        return true
    }

    /** Choke: the furthest player is infected; the virus coughs, drains, and spreads to anyone beside them (OSRS's). */
    fun choke(n: NPC) {
        sendChat(n, "Let the virus flow through you!")
        n.animate(Animation(NexIds.ANIM_CAST, Priority.HIGH))
        chamberPlayers().maxByOrNull { distance(n, it) }?.let { infect(it) }
    }

    private val MASKS = setOf(4164, 1506, 13263) // facemask, gas mask, slayer helmet: half the virus

    fun infect(p: Player) {
        if (infected.containsKey(p)) { infected[p] = virusTicks(p); return }
        infected[p] = virusTicks(p)
        sendMessage(p, "You have been infected by Nex's virus!")
        GameWorld.Pulser.submit(object : Pulse(2) {
            override fun pulse(): Boolean {
                val left = (infected[p] ?: return true) - 2
                if (left <= 0 || nex == null || !p.isActive || !NexIds.CHAMBER.insideBorder(p)) { infected.remove(p); return true }
                infected[p] = left
                sendChat(p, "*Cough*")
                p.skills.decrementPrayerPoints(2.0)
                val stat = listOf(Skills.ATTACK, Skills.STRENGTH, Skills.RANGE, Skills.MAGIC).maxByOrNull { p.skills.getLevel(it) }!!
                p.skills.updateLevel(stat, -1, p.skills.getStaticLevel(stat) - 10)
                for (o in chamberPlayers()) if (o !== p && o.location.withinDistance(p.location, 1)) infect(o)
                return false
            }
        })
    }

    private fun virusTicks(p: Player): Int = if (p.equipment.toArray().any { it != null && it.id in MASKS }) 15 else 30

    /** Drag: a player within 6 tiles is pulled beside her, stunned and their prayers turned off (1/4, 1/8 praying magic). */
    private fun dragRoll(n: NPC): Boolean {
        val p = chamberPlayers().filter { distance(n, it) in 2..6 }.randomOrNull() ?: return false
        if (RandomFunction.random(if (p.prayer.get(PrayerType.PROTECT_FROM_MAGIC)) 8 else 4) != 0) return false
        n.animate(Animation(NexIds.ANIM_SPIN, Priority.HIGH))
        val to = Location.create(n.centerLocation.x + Integer.signum(p.location.x - n.centerLocation.x) * 2, n.centerLocation.y + Integer.signum(p.location.y - n.centerLocation.y) * 2, 0)
        teleport(p, if (RegionManager.isTeleportPermitted(to)) to else p.location)
        stun(p, 3)
        prayersOff(p)
        sendMessage(p, "Nex drags you towards her!")
        return true
    }

    private val AISLES = listOf(
        Location.create(2925, 5216, 0) to Location.create(2925, 5190, 0), Location.create(2925, 5190, 0) to Location.create(2925, 5216, 0),
        Location.create(2912, 5203, 0) to Location.create(2936, 5203, 0), Location.create(2936, 5203, 0) to Location.create(2912, 5203, 0),
    )

    /** No Escape: "There is..." she looks down an aisle; "NO ESCAPE!" she dashes along it, up to 50 to everyone on it. */
    fun noEscape(n: NPC) {
        val (from, to) = AISLES.random()
        sendChat(n, "There is...")
        teleport(n, from)
        face(n, to)
        GameWorld.Pulser.submit(object : Pulse(2) {
            override fun pulse(): Boolean {
                if (nex !== n) return true
                sendChat(n, "NO ESCAPE!")
                n.animate(Animation(NexIds.ANIM_DASH, Priority.HIGH))
                val vertical = from.x == to.x
                for (p in chamberPlayers()) {
                    val onLine = if (vertical) abs(p.location.x - (from.x + 1)) <= 1 else abs(p.location.y - (from.y + 1)) <= 1
                    if (onLine) hit(n, p, 50, CombatStyle.MELEE, 0.0, 1, accuracy = false)
                }
                teleport(n, to)
                return true
            }
        })
    }

    /** Shadow Smash: shadows under every player; 3 ticks later up to 50 to whoever hasn't moved off theirs. */
    fun shadowSmash(n: NPC) {
        sendChat(n, "Fear the shadow!")
        n.animate(Animation(NexIds.ANIM_SMASH, Priority.HIGH))
        val marks = chamberPlayers().associateWith { it.location }
        marks.values.forEach { Graphics.send(Graphics(NexIds.SHADOW_HIT), it) }
        GameWorld.Pulser.submit(object : Pulse(3) {
            override fun pulse(): Boolean {
                if (nex !== n) return true
                for ((p, at) in marks) if (p.location == at) hit(n, p, 50, CombatStyle.RANGE, 0.0, 0, accuracy = false)
                return true
            }
        })
    }

    /** Embrace Darkness: the chamber dark for 30 ticks to those near her, and pure shadow on anyone who stays beside her. */
    fun embraceDarkness(n: NPC) {
        sendChat(n, "Embrace darkness!")
        n.animate(Animation(NexIds.ANIM_CAST_ALT, Priority.HIGH))
        darkUntil = GameWorld.ticks + 30
        GameWorld.Pulser.submit(object : Pulse(2) {
            override fun pulse(): Boolean {
                val done = nex !== n || GameWorld.ticks >= darkUntil
                for (p in chamberPlayers()) {
                    val near = distance(n, p) <= 3
                    if (!done && near) openOverlay(p, 96) else Prison.showCount(p)
                    if (!done && distance(n, p) <= 2) { p.impactHandler.manualHit(n, RandomFunction.random(4, 10), HitsplatType.NORMAL); playHurtAudio(p) }
                }
                return done
            }
        })
    }

    /** Blood Siphon: she kneels for 8 ticks, every hit on her healing her, and calls up blood reavers. */
    fun bloodSiphon(n: NPC) {
        sendChat(n, "A siphon will solve this!")
        killReavers(heal = true)
        n.visualize(Animation(NexIds.ANIM_SIPHON, Priority.HIGH), Graphics(NexIds.SPOT_SIPHON))
        siphoning = true
        val count = (1 + chamberPlayers().size).coerceIn(2, 8)
        repeat(count) {
            val at = Location.create(n.centerLocation.x + RandomFunction.random(-4, 4), n.centerLocation.y + RandomFunction.random(-4, 4), 0)
            if (!RegionManager.isTeleportPermitted(at)) return@repeat
            val r = NPC(NexIds.SIPHON_REAVER, at)
            r.isRespawn = false
            r.init()
            reavers += r
        }
        n.lock(8)
        GameWorld.Pulser.submit(object : Pulse(8) { override fun pulse(): Boolean { siphoning = false; return true } })
    }

    private fun killReavers(heal: Boolean) {
        for (r in reavers) if (r.isActive && r.skills.lifepoints > 0) {
            if (heal) nex?.skills?.heal(r.skills.lifepoints)
            r.clear()
        }
        reavers.clear()
    }

    /** Blood Sacrifice: one player marked; 6 ticks later, unless 7 tiles from her, up to 50 through prayer that heals her. */
    fun bloodSacrifice(n: NPC) {
        val p = chamberPlayers().randomOrNull() ?: return
        sendChat(n, "I demand a blood sacrifice!")
        p.graphics(Graphics(NexIds.BLOOD_HIT))
        sendMessage(p, "<col=ff0000>Nex has marked you for a blood sacrifice! RUN!</col>")
        GameWorld.Pulser.submit(object : Pulse(6) {
            override fun pulse(): Boolean {
                if (nex !== n || !p.isActive) return true
                if (distance(n, p) < 7) {
                    val d = hit(n, p, 50, CombatStyle.MAGIC, 0.0, 0, accuracy = false)
                    n.skills.heal(d)
                    p.skills.decrementPrayerPoints(p.skills.prayerPoints / 3)
                    for (o in chamberPlayers()) if (o !== p && o.location.withinDistance(p.location, 1)) {
                        hit(n, o, 12, CombatStyle.MAGIC, 0.0, 0, accuracy = false)
                        o.skills.decrementPrayerPoints(o.skills.prayerPoints / 3)
                    }
                } else sendMessage(p, "You escape the blood sacrifice.")
                return true
            }
        })
    }

    /** Containment: icicles burst from the floor all round her: up to 60 and prayers off for anyone within 2 of her. */
    fun containment(n: NPC) {
        sendChat(n, "Contain this!")
        n.animate(Animation(NexIds.ANIM_BLAST, Priority.HIGH))
        val c = n.centerLocation
        for (dx in -3..3) for (dy in -3..3) if (abs(dx) == 3 || abs(dy) == 3) Graphics.send(Graphics(NexIds.ICE_HIT), c.transform(dx, dy, 0))
        for (p in chamberPlayers()) if (distance(n, p) <= 3) {
            hit(n, p, 60, CombatStyle.RANGE, 0.5, 1, accuracy = false)
            prayersOff(p)
        }
    }

    /** Ice Prison: the target (and anyone on their tile) frozen in a ring of ice; it shatters 7 ticks later for up to 75. */
    fun icePrison(n: NPC) {
        val p = chamberPlayers().randomOrNull() ?: return
        sendChat(n, "Die now, in a prison of ice!")
        n.animate(Animation(NexIds.ANIM_SMASH, Priority.HIGH))
        val at = p.location
        val trapped = chamberPlayers().filter { it.location == at }
        for (dx in -1..1) for (dy in -1..1) if (dx != 0 || dy != 0) Graphics.send(Graphics(NexIds.ICE_HIT), at.transform(dx, dy, 0))
        for (t in trapped) { registerTimer(t, spawnTimer("frozen", 7, false)); prayersOff(t) }
        GameWorld.Pulser.submit(object : Pulse(7) {
            override fun pulse(): Boolean {
                if (nex !== n) return true
                for (t in trapped) if (t.isActive && t.location == at) hit(n, t, 75, CombatStyle.RANGE, 0.5, 0, accuracy = false)
                return true
            }
        })
    }

    // ---- death and loot

    /** Wrath: "Taste my wrath!" and 3 ticks later up to 50 to everyone within 2 tiles of her. */
    fun wrath(n: NPC) {
        sendChat(n, "Taste my wrath!")
        val c = n.centerLocation
        Graphics.send(Graphics(NexIds.SPOT_WRATH), c)
        for (dx in intArrayOf(-2, 2)) for (dy in intArrayOf(-2, 2)) Graphics.send(Graphics(NexIds.SPOT_WRATH_RISE), c.transform(dx, dy, 0))
        val players = chamberPlayers()
        GameWorld.Pulser.submit(object : Pulse(3) {
            override fun pulse(): Boolean {
                for (p in players) if (p.isActive && max(abs(p.location.x - c.x), abs(p.location.y - c.y)) <= 3) {
                    val dmg = RandomFunction.random(51)
                    p.impactHandler.manualHit(n, dmg, HitsplatType.NORMAL)
                    sound(p, null, dmg)
                }
                return true
            }
        })
    }

    fun died(n: NPC) {
        mages.values.forEach { if (it.isActive) it.clear() }
        mages.clear()
        killReavers(heal = false)
        GameWorld.Pulser.submit(object : Pulse(30) { override fun pulse(): Boolean { if (nex === n) { nex = null }; return true } })
    }

    /** Each player who did a twentieth of her hitpoints: a share of the loot (NexLoot). */
    fun shares(n: NPC): Map<Player, Double> {
        val log = n.impactHandler.playerImpactLog
        val total = log.values.sum().coerceAtLeast(1)
        return log.mapNotNull { (uid, dmg) ->
            val p = core.game.world.repository.Repository.getPlayerByUid(uid) ?: return@mapNotNull null
            if (p.isArtificial || dmg < 170) null else p to dmg.toDouble() / total
        }.toMap()
    }
}

/** Nex's loot (OSRS's table, with the 2011 table's virtus and the zaryte crossbow in the nihil horn's place). */
object NexLoot {
    /** Uniques by weight out of 18: torva 2 each, virtus 2 each, the zaryte crossbow 2, the vambraces 3, the hilt 1. */
    val UNIQUES = listOf(
        NexIds.TORVA_HELM to 2, NexIds.TORVA_BODY to 2, NexIds.TORVA_LEGS to 2, NexIds.VIRTUS_MASK to 2, NexIds.VIRTUS_TOP to 2,
        NexIds.VIRTUS_BOTTOM to 2, NexIds.ZARYTE_CROSSBOW to 2, NexIds.ZARYTE_VAMBRACES to 3, NexIds.ANCIENT_HILT to 1,
    )
    const val UNIQUE_ONE_IN = 43
    const val PET_ONE_IN = 500

    /** (id, min, max, weight, noted): OSRS's runes and ammunition (its dragon bolts, content.item.DragonBolts), resources, consumables and coins. */
    private val COMMON = listOf(
        Triple(556, 123..1365, 3), Triple(554, 100..1500, 3), Triple(565, 84..325, 8), Triple(560, 85..299, 8), Triple(555, 193..1500, 3),
        Triple(566, 86..227, 8), Triple(content.item.DragonBolts.UNF, 12..283, 8), Triple(content.item.DragonBolts.ENCHANTED[9], 11..29, 3), Triple(2, 42..1000, 8),
        Triple(573, 6..100, 8), Triple(453, 23..300, 3), Triple(451, 2..30, 3), Triple(1619, 3..80, 8), Triple(1617, 3..64, 8),
        Triple(245, 4..64, 8), Triple(385, 10..10, 8), Triple(6685, 1..10, 8), Triple(995, 8539..26748, 3),
    )
    private val NOTED = setOf(573, 453, 451, 1619, 1617, 245, 385, 6685)

    fun unique(): Int {
        var r = RandomFunction.random(UNIQUES.sumOf { it.second })
        for ((id, w) in UNIQUES) { if (r < w) return id; r -= w }
        return UNIQUES.last().first
    }

    fun common(): Item {
        var r = RandomFunction.random(COMMON.sumOf { it.third })
        for ((id, range, w) in COMMON) if (r < w) {
            val amount = RandomFunction.random(range.first, range.last + 1)
            val item = Item(id, amount)
            return if (id in NOTED) Item(item.noteChange, amount) else item
        } else r -= w
        return Item(995, 10000)
    }

    /** Loot for each eligible player on Nex's tile: the MVP's big bones, a unique by share, else a common drop, and the pet. */
    fun distribute(n: NPC) {
        val shares = NexFight.shares(n)
        val mvp = shares.maxByOrNull { it.value }?.key
        for ((p, share) in shares) {
            content.data.BossKillCounter.addToBossKillCount(p, n.id)
            val got = ArrayList<Item>()
            if (p === mvp) got += Item(532)
            val oneIn = (UNIQUE_ONE_IN / (share * if (p === mvp) 1.1 else 1.0)).toInt().coerceAtLeast(1)
            got += if (platform.scaling.Drops.roll(oneIn)) Item(unique()) else common()
            if (platform.scaling.Drops.roll((PET_ONE_IN / share).toInt().coerceAtLeast(1))) {
                got += Item(NexIds.NEXLING_ITEM)
                sendMessage(p, "<col=ef1020>You have a funny feeling like you're being followed.</col>")
            }
            content.system.CollectionLog.obtain(p, got, true)
            content.boss.UniqueDrop.got(p, got)
            got.forEach { if (it.id == 995) platform.market.CoinFlow.into(p, "drops", it.amount.toLong()) }
            for (item in got) produceGroundItem(p, item.id, item.amount, n.location)
        }
    }
}

/** Nex: her attacks through [NexFight], the siphon, Deflect Melee, the mages' shield on her, Wrath and the loot. */
class NexBehavior : NPCBehavior(NexIds.NEX) {
    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = NexSwing

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (NexFight.spawning) return false
        return super.canBeAttackedBy(self, attacker, style, shouldSendMessage)
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        var dmg = max(0, state.estimatedHit) + max(0, state.secondaryHit)
        if (NexFight.siphoning && dmg > 0) {
            self.skills.heal(dmg)
            state.estimatedHit = 0; state.secondaryHit = -1
            return
        }
        if (NexFight.curse == NexFight.Curse.DEFLECT_MELEE && state.style == CombatStyle.MELEE && dmg > 0) {
            attacker.impactHandler.manualHit(self, max(1, dmg / 10), HitsplatType.NORMAL)
            attacker.graphics(Graphics(NexIds.SPOT_LEECH_HIT))
            state.estimatedHit = 0; state.secondaryHit = -1
            return
        }
        // shielded until the phase's mage dies: she can't be hurt below its threshold
        val floor = if (NexFight.phase == NexFight.Phase.ZAROS) 0 else NexFight.phase.threshold
        val room = max(0, self.skills.lifepoints - floor)
        if (NexFight.phase != NexFight.Phase.ZAROS && dmg > room) {
            state.estimatedHit = room; state.secondaryHit = -1
            dmg = room
        }
    }

    /** The siphon and the line hold for what is no swing's hit too: a ruby bolt's effect, a recoil, a poison. */
    override fun takes(self: NPC, hit: Int, state: BattleState?): Int {
        if (NexFight.siphoning) { self.skills.heal(hit); return 0 }
        val taken = min(hit, max(0, self.skills.lifepoints - NexFight.phase.threshold))
        NexFight.checkThreshold(self, self.skills.lifepoints - taken)
        return taken
    }

    override fun onDeathStarted(self: NPC, killer: Entity) = NexFight.wrath(self)

    override val lootsEachPlayer get() = true

    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        drops.clear()
        NexLoot.distribute(self)
    }

    override fun onDeathFinished(self: NPC, killer: Entity) = NexFight.died(self)

    override fun canSelectTarget(self: NPC, target: Entity): Boolean = target is Player && !target.isArtificial && NexIds.CHAMBER.insideBorder(target)
}

/** Nex's swing: [NexFight.attack] does the attack and its hits; the combat pulse only keeps her time (4 ticks). */
object NexSwing : MagicSwingHandler() {
    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val n = entity as? NPC ?: return -1
        val p = victim as? Player ?: return -1
        NexFight.attack(n, p)
        state?.estimatedHit = 0 // [NexFight.hit] does the hits and their sounds; anything but 0 here cries out at every attack
        return 1
    }

    override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {}
    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {}
    override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {}
}

/** The four mages: untouchable until Nex calls on theirs, then they fight back (Glacies freezes); a death moves the fight on. */
class NexMageBehavior : NPCBehavior(*NexIds.MAGES) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (!NexFight.isVulnerable(self.id)) {
            if (shouldSendMessage && attacker is Player) sendMessage(attacker, "${self.name} is protected by Nex's power.")
            return false
        }
        return super.canBeAttackedBy(self, attacker, style, shouldSendMessage)
    }

    override fun canSelectTarget(self: NPC, target: Entity): Boolean = NexFight.isVulnerable(self.id) && target is Player && NexIds.CHAMBER.insideBorder(target)

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (self.id == NexIds.GLACIES && state.estimatedHit > 0 && victim is Player && !hasTimerActive(victim, "frozen:immunity"))
            registerTimer(victim, spawnTimer("frozen", 6, true))
    }

    override fun onDeathFinished(self: NPC, killer: Entity) = NexFight.mageDied(self.id)
}

/** The siphon's reavers: their hits heal them half (OSRS's), and they go when the next siphon or phase comes. */
class SiphonReaverBehavior : NPCBehavior(NexIds.SIPHON_REAVER) {
    override fun canSelectTarget(self: NPC, target: Entity): Boolean = target is Player && NexIds.CHAMBER.insideBorder(target)
}

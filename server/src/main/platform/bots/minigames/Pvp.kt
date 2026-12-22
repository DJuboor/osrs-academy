package platform.bots.minigames

import core.game.container.impl.EquipmentContainer
import core.api.hasTimerActive
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.combat.spell.MagicSpell
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import kotlin.random.Random

/**
 * How a bot in its own gear fights another player, in every game that lets it (Castle Wars, Bounty Hunter, Clan Wars
 * and its free-for-all arenas, Fist of Guthix, the Duel Arena): one model of a 2009 player, so the games differ in
 * their rules and tactics and not in how well anyone can fight.
 *
 * A bot fights with the kit it wears ([kit]): a mage casts from its book with the runes it carries, a ranger shoots,
 * a meleer swings; one that packs a second style ([Gear.swaps]) changes to it with its weapon ([Arms]). What separates a
 * novice from an elite player is [Competence], in how well each thing is done and in which [Trick]s a bot knows at all:
 * - whom it picks ([choose]): a novice hits whoever is nearest and stays on them; an average player turns on whoever
 *   is hitting it; a skilled one piles whoever its side is already on and goes for the hurt; an elite one also leaves
 *   a target who is praying against it for one who is not.
 * - prayer ([pray]): many novices never pray; the rest protect against the swing they expect next ([expect]) after a
 *   delay that shortens with skill (a novice takes several hits to notice a change, an elite player a tick), and the
 *   skilled keep a boost up for their own style.
 * - swaps ([Arms]): the swing goes out in the style the foe is not praying against, from where it can reach.
 * - freezes ([spell], [Footwork.step]): ice on a foe that is loose, blood on one that is held, and the recharge spent out
 *   of a held foe's reach or under it.
 * - eating ([sustain]): the threshold is the competence's; the skilled eat before the hardest hit the foe could land, with
 *   a karambwan on top when one hit would kill; [Footwork.breakOff] eats out of reach and comes back.
 * - specials ([specials]): now and then, or saved for a foe one special can finish.
 * - nerve ([beaten]): out of food and nearly dead, the skilled back off where a novice fights to the death.
 *
 * A bot goes by what a player sees: what others wear, their overheads, hitpoint bars, combat levels and swings.
 *
 * [PopulationController] calls [tick] for every bot; a game's brain calls [fight], or [pray], [sustain] and [engage].
 */
object Pvp {
    enum class Style(val protect: PrayerType) {
        MELEE(PrayerType.PROTECT_FROM_MELEE), RANGED(PrayerType.PROTECT_FROM_MISSILES), MAGIC(PrayerType.PROTECT_FROM_MAGIC)
    }

    /** What only some players know to do: the chance that a novice, an average, a skilled and an elite bot does. */
    enum class Trick(vararg val known: Double) {
        /** expects the style a foe's last swings and its reach point to, not only the weapon it holds */
        READ(0.0, 0.15, 0.7, 1.0),
        /** ice for the loose and blood for the held, and the recharge spent out of a held foe's reach */
        STEP(0.0, 0.15, 0.65, 1.0),
        /** a karambwan on top of a fish when one hit would kill */
        COMBO(0.0, 0.1, 0.7, 1.0),
        /** specials saved for a foe they can finish */
        TIMED_SPEC(0.0, 0.25, 0.85, 1.0),
        /** steps clear of the others under a caster's eye */
        SPREAD(0.0, 0.3, 0.7, 1.0),
        /** breaks off to eat and comes back */
        HEAL(0.0, 0.2, 0.7, 1.0),
    }

    /** Whether [bot] has [trick] in it, drawn once for its competence. */
    fun knows(bot: MinigameBot, trick: Trick): Boolean = bot.memory.getOrPut("knows:$trick:${bot.profile.competence}") { Random.nextDouble() < trick.known[bot.profile.competence.ordinal] } as Boolean

    private val SLIPS = doubleArrayOf(0.5, 0.25, 0.1, 0.03)
    /** Now and then a bot gets a choice wrong, the less the better it is. */
    fun slips(bot: MinigameBot): Boolean = Random.nextDouble() < SLIPS[bot.profile.competence.ordinal]

    /** ancient spells best first: ice and blood barrage, blitz, burst, rush */
    private val ANCIENT = intArrayOf(3, 7, 1, 5, 2, 6, 0, 4)
    /** standard spells best first: fire and water wave, blast, bolt, strike */
    private val MODERN = intArrayOf(55, 48, 38, 27, 20, 14, 8, 4)
    private val ICE = 0..3
    /** entangle, snare, bind */
    private val BINDS = intArrayOf(56, 30, 12)
    private const val KARAMBWAN = 3144
    /** a target stays the bot's own fight for this many ticks after its brain last sent it at them */
    private const val ON_TICKS = 12
    private const val ANCIENT_STAFF = 4675

    /** The style of the weapon in [p]'s hand (or of its autocast). */
    fun kit(p: Player): Style {
        if (p.properties.autocastSpell != null) return Style.MAGIC
        val held = p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.name?.lowercase() ?: return Style.MELEE
        return when {
            held.contains("bow") || held.contains("dart") || held.contains("knife") || held.contains("javelin") || held.contains("thrownaxe") -> Style.RANGED
            held.contains("staff") || held.contains("wand") -> Style.MAGIC
            else -> Style.MELEE
        }
    }

    /** The bot's own style: its main weapon's, whatever it holds this moment (a spec weapon, a game's own item). */
    fun kit(bot: MinigameBot): Style {
        val main = bot.player.getAttribute(Gear.MAIN, 0)
        if (main == 0) return kit(bot.player)
        val name = Item(main).name.lowercase()
        return when { name.contains("bow") -> Style.RANGED; name.contains("staff") -> Style.MAGIC; else -> Style.MELEE }
    }

    /** The style [o] is hitting with, or would: its swing if it is attacking, else what it holds. */
    fun styleOf(o: Player): Style {
        val pulse = o.properties.combatPulse
        if (pulse.isAttacking) return when (pulse.style) { CombatStyle.RANGE -> Style.RANGED; CombatStyle.MAGIC -> Style.MAGIC; else -> Style.MELEE }
        return kit(o)
    }

    /** The style [o] is praying against, if any. */
    fun protecting(o: Player): Style? = Style.values().firstOrNull { o.prayer.get(it.protect) }

    /** Runes for a few hundred casts and, with an ancient staff in hand and the Magic for it, the ancient book. */
    fun equipMage(p: Player) {
        val ancient = p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id == ANCIENT_STAFF && p.skills.getStaticLevel(Skills.MAGIC) >= 58
        if (ancient) p.spellBookManager.setSpellBook(SpellBook.ANCIENT)
        // air, water, earth, fire, chaos, death, blood
        for (rune in intArrayOf(556, 555, 557, 554, 562, 560, 565)) p.inventory.add(Item(rune, 2000))
    }

    // ---- fighting ---------------------------------------------------------------------------------------------------

    /**
     * Every tick, before the bot's brain thinks: its special, the step in its recharge, its change of style before the swing.
     * Nothing for a bot whose fight a policy plays, and no more than the special for one its brain hasn't sent at anyone.
     */
    fun tick(bot: MinigameBot) {
        if (platform.rl.Seats.driven(bot.player)) return
        val foe = target(bot)?.takeIf { Footwork.isAway(bot) || bot.now - (bot.memory["pvp:on"] as? Int ?: -ON_TICKS) < ON_TICKS }
        if (foe == null || !bot.canAttack(foe)) { Footwork.leave(bot); specials(bot); return }
        if (Footwork.away(bot, foe)) return
        if (Footwork.step(bot, foe)) return
        specials(bot)
        Arms.turn(bot, foe)
    }

    /** Attacks [foe] with the bot's kit and keeps at it: a mage casts spell by spell, as a player clicks them. */
    fun engage(bot: MinigameBot, foe: Player) {
        platform.rl.Seats.shadow(bot, foe) // a measuring world's shadow seat (rl_seats_shadow), nothing here changed by it
        bot.memory["pvp:target"] = foe
        bot.memory["pvp:on"] = bot.now
        bot.task = "fighting ${foe.username}"
        bot.player.settings.isRunToggled = true
        if (Footwork.isBusy(bot)) return // mid-step or out eating: [tick] sends it back in
        swing(bot, foe)
    }

    /** A fight is over and its rules with it: whom the bot was on, what it had seen of them, and back in its own kit. */
    fun forget(bot: MinigameBot) {
        for (k in listOf("target", "on", "praying", "seen", "prayAt", "threat", "swings", "open")) bot.memory.remove("pvp:$k")
        Footwork.forget(bot)
        Arms.forget(bot)
    }

    /** With neither food nor prayer allowed the first hits decide it: a full bar goes on the first swing, till [forget]. */
    fun openWithSpecial(bot: MinigameBot) { bot.memory["pvp:open"] = true }

    /** The click that attacks [foe] with what the bot holds. */
    internal fun swing(bot: MinigameBot, foe: Player) {
        val p = bot.player
        if (kit(bot) == Style.MAGIC && cast(bot, foe)) return
        if (p.properties.combatPulse.getVictim() !== foe || !p.properties.combatPulse.isAttacking) bot.attack(foe)
    }

    /** The mage's spell at [foe], a player or a creature; false when it has the runes or the level for none: then the staff, as a mage with an empty pouch did. */
    fun cast(bot: MinigameBot, foe: Entity): Boolean {
        if (!staffed(bot.player)) return false
        val spell = spellId(bot, foe as? Player) ?: return false
        Route.stop(bot)
        if (foe !is Player) Footwork.turnAway(bot)
        MagicSpell.castSpell(bot.player, book(bot.player), spell, foe) // false while the last cast's delay runs: the next decision tries again
        return true
    }

    /** Ancient spells go out only from a staff that autocasts them, never with a special's weapon or a standard in hand. */
    internal fun staffed(p: Player) = book(p) != SpellBook.ANCIENT || WeaponInterface.autocastsAncients(p.equipment.get(EquipmentContainer.SLOT_WEAPON))

    private fun book(p: Player) = if (p.spellBookManager.spellBook == SpellBook.ANCIENT.interfaceId) SpellBook.ANCIENT else SpellBook.MODERN

    /** The spell the bot would cast at [foe] (null: at anyone), or null when it has the runes or the level for none. */
    fun spell(bot: MinigameBot, foe: Player?): CombatSpell? = spellId(bot, foe)?.let { book(bot.player).getSpell(it) as? CombatSpell }

    /** The best it can cast; a bot that knows freezes binds a loose foe and doesn't waste ice on one that is held or just was. */
    private fun spellId(bot: MinigameBot, foe: Player?): Int? {
        val p = bot.player
        val book = book(p)
        fun can(id: Int) = (book.getSpell(id) as? CombatSpell)?.meetsRequirements(p, false, false) == true
        if (book == SpellBook.ANCIENT) {
            val best = ANCIENT.firstOrNull { can(it) } ?: return null
            if (foe == null || !knows(bot, Trick.STEP)) return best
            val loose = held(foe) == 0 && !hasTimerActive(foe, "frozen:immunity")
            return if (loose) ANCIENT.firstOrNull { it in ICE && can(it) } ?: best
                else if (bot.hp < bot.maxHp * 0.8) ANCIENT.firstOrNull { it !in ICE && can(it) } ?: best else best
        }
        if (foe != null && knows(bot, Trick.STEP) && held(foe) == 0 && kit(foe) == Style.MELEE && p.inventory.containsItem(Item(NATURE)) &&
            (p.getAttribute("entangleDelay", 0) <= GameWorld.ticks)) BINDS.firstOrNull { can(it) }?.let { return it }
        return MODERN.firstOrNull { can(it) }
    }
    private const val NATURE = 561

    /** Whether the bot's next spell would hold [foe] where it stands. */
    internal fun binds(bot: MinigameBot, foe: Player): Boolean {
        if (held(foe) > 0 || hasTimerActive(foe, "frozen:immunity")) return false
        val id = spellId(bot, foe) ?: return false
        return if (book(bot.player) == SpellBook.ANCIENT) id in ICE else id in BINDS
    }

    /** Ticks [p] stays held where it stands: by ice (which shows on it), or about as many as a bind has left. */
    fun held(p: Player): Int = p.timers.getTimer("frozen")?.let { maxOf(0, it.nextExecution - GameWorld.ticks) } ?: if (p.locks.isMovementLocked) 3 else 0

    /** Ticks before [p] can swing again. */
    fun wait(p: Player): Int = maxOf(0, p.properties.combatPulse.getNextAttack() - GameWorld.ticks)

    /** Tiles between two places, a diagonal as one. */
    fun gap(a: Location, b: Location): Int = if (a.z != b.z) 99 else maxOf(Math.abs(a.x - b.x), Math.abs(a.y - b.y))

    /** Holding a Castle Wars standard: wielding anything else drops it. */
    internal fun handsFull(p: Player) = content.minigame.castlewars.CastleWarsGame.carrying(p) != null

    /** The player the bot is on, while they are still worth being on. */
    fun target(bot: MinigameBot): Player? = (bot.memory["pvp:target"] as? Player)?.takeIf { it.isActive && it.skills.lifepoints > 0 }

    /** Whoever is hitting the bot now (their swing is at it), nearest first. */
    fun attackers(bot: MinigameBot, foes: Collection<Player>): List<Player> =
        foes.filter { it.isActive && it.properties.combatPulse.isAttacking && it.properties.combatPulse.getVictim() === bot.player }
            .sortedBy { it.location.getDistance(bot.player.location) }

    /**
     * Whom to fight, of the [foes] the game allows (already filtered to those it may attack and can reach): by the
     * bot's competence, as the object's comment tells. [allies] are the bots on its side, whose targets a skilled bot
     * joins. Null when there is nobody.
     */
    fun choose(bot: MinigameBot, foes: Collection<Player>, allies: Collection<MinigameBot> = emptyList()): Player? {
        if (foes.isEmpty()) return null
        val p = bot.player
        val current = target(bot)?.takeIf { it in foes }
        val near = { o: Player -> o.location.getDistance(p.location) }
        val on = attackers(bot, foes).firstOrNull()
        return when (bot.profile.competence) {
            // tunnel vision: the first one it went for, till one of them drops
            Competence.NOVICE -> current ?: foes.minByOrNull(near)
            // fights whoever fights it
            Competence.AVERAGE -> on ?: current ?: foes.minByOrNull(near)
            else -> {
                // the side's pile, then the hurt, then the near; an elite player won't waste hits on the right prayer
                val mine = kit(bot)
                val piled = allies.mapNotNull { target(it) }.filter { it in foes }.groupingBy { it }.eachCount()
                val pool = if (bot.profile.competence == Competence.ELITE) foes.filter { protecting(it) != mine }.ifEmpty { foes } else foes
                // sticking with the current target is worth a little, so a pile doesn't flicker between two
                pool.minByOrNull { o ->
                    val hp = o.skills.lifepoints.toDouble() / o.skills.maximumLifepoints.coerceAtLeast(1)
                    hp * 30 + near(o) * 1.5 - (piled[o] ?: 0) * 6 - (if (o === current) 5 else 0) - (if (o === on) 4 else 0)
                }
            }
        }
    }

    // ---- staying alive ----------------------------------------------------------------------------------------------

    /**
     * Eats when low ([eatLine]) from [foods]. True if the bot ate and has lost its turn to it; an elite player eats and still
     * acts, and a novice now and then forgets to eat at all until it is nearly dead. A bot out of the fight to eat eats there.
     */
    fun sustain(bot: MinigameBot, vararg foods: Int): Boolean {
        val c = bot.profile.competence
        if (Footwork.isAway(bot)) return false
        if (c == Competence.NOVICE && bot.hp > bot.maxHp * 0.15 && Random.nextInt(3) == 0) return false
        if (bot.hp > eatLine(bot) || finishes(bot)) return false
        if (!eat(bot, foods)) return false
        return c != Competence.ELITE
    }

    /** The hitpoints a bot eats at: its competence's share, or for the skilled in a fight a little over the hardest hit it could take. */
    internal fun eatLine(bot: MinigameBot): Int {
        val share = bot.maxHp * bot.profile.competence.eatAt
        val threat = (bot.memory["pvp:threat"] as? Player)?.takeIf { it.isActive && it.properties.combatPulse.getVictim() === bot.player }
        if (threat == null || bot.profile.competence.ordinal < Competence.SKILLED.ordinal) return share.toInt()
        val line = (hardest(threat, styleOf(threat)) * 1.1 + 2).coerceIn(bot.maxHp * 0.3, bot.maxHp * 0.65)
        // more than one can be hitting it where the place allows it: never later than its habit
        return (if (bot.player.properties.isMultiZone) maxOf(line, share) else line).toInt()
    }

    /** A skilled bot with its swing due at a foe one hit from dead swings first, unless it could die before it does. */
    private fun finishes(bot: MinigameBot): Boolean {
        if (bot.profile.competence.ordinal < Competence.SKILLED.ordinal || wait(bot.player) > 1) return false
        val foe = target(bot)?.takeIf { bot.player.properties.combatPulse.getVictim() === it } ?: return false
        return foe.skills.lifepoints <= hardest(bot.player, kit(bot)) / 3 && bot.hp > hardest(foe, styleOf(foe)) / 2
    }

    /** One bite of [foods], the first carried, and a karambwan on top when the foe could kill in one hit. True if anything went down. */
    internal fun eat(bot: MinigameBot, foods: IntArray): Boolean {
        val threat = bot.memory["pvp:threat"] as? Player
        var ate = foods.any { bite(bot, it) }
        val deadly = threat != null && bot.hp <= hardest(threat, styleOf(threat))
        if ((deadly || !ate && foods.none { bot.player.inventory.containsItem(Item(it)) }) && bot.hp < bot.maxHp && (!ate || knows(bot, Trick.COMBO)) && bite(bot, KARAMBWAN)) {
            if (ate) count(bot, "combos")
            ate = true
        }
        return ate
    }

    /** Eats one [id]; false when there is none or the last bite is still going down (the option answers true to both). */
    private fun bite(bot: MinigameBot, id: Int): Boolean {
        val p = bot.player
        val slot = p.inventory.getSlot(Item(id))
        if (slot < 0) return false
        val had = p.inventory.getAmount(id)
        InteractionListeners.run(id, IntType.ITEM, "eat", p, p.inventory.get(slot))
        if (p.inventory.getAmount(id) >= had) return false
        count(bot, "food")
        return true
    }

    /** Tallies in the bot's memory of what it has done in its fights, for whoever measures them. */
    internal fun count(bot: MinigameBot, what: String) { bot.memory["pvp:$what"] = (bot.memory["pvp:$what"] as? Int ?: 0) + 1 }

    /**
     * About the hardest hit [o] can land in [style], as anyone can judge it: the levels its combat level points to and the
     * strength of what it wears. A prayer against it takes its share off.
     */
    fun hardest(o: Player, style: Style): Int {
        val level = (o.properties.currentCombatLevel / 1.22).coerceIn(1.0, 99.0)
        val b = o.properties.bonuses
        return when (style) {
            Style.MELEE -> (level * 1.15 + 11) * (b[11] + 64) / 640
            Style.RANGED -> (level * 1.1 + 8) * (b[14] + 64) / 640
            Style.MAGIC -> level * 0.31
        }.toInt().coerceAtLeast(1)
    }

    // ---- specials ---------------------------------------------------------------------------------------------------

    /** What each special weapon can take off in one go, in hardest hits; the rest 1.2. */
    private val FINISH = mapOf(Gear.DCLAWS to 1.6, Gear.DDS to 1.8, Gear.DRAGON_DAGGER to 1.8, Gear.AGS to 1.35, Gear.DARK_BOW to 1.7, Gear.MSB to 1.6, Gear.GMAUL to 1.0)

    /**
     * Spec switching, as players did: in a fight with energy for it the bot wields the spec weapon from its pack
     * ([Gear.SPEC]), turns the special bar on and swings; once the energy is spent or the fight is over it wields its main
     * weapon ([Gear.MAIN]) and shield again. A bow that specs itself only needs the bar. When: most do it now and then,
     * more often on a hurt target; one that times them ([Trick.TIMED_SPEC]) waits for its swing to be due, the foe in reach,
     * and hitpoints one special can finish, a prayer up against it counted (or a full bar to open with).
     * The game's own rules (a duel's, an arena's) still decide whether the spec lands. A Castle Wars standard in hand stays
     * there: wielding anything else drops it.
     */
    fun specials(bot: MinigameBot) {
        val p = bot.player
        val spec = p.getAttribute(Gear.SPEC, 0)
        if (spec == 0 || handsFull(p)) return
        if (platform.rl.Seats.driven(p)) return // a seated bot's specials are its policy's
        val main = p.getAttribute(Gear.MAIN, 0)
        val cost = Gear.SPEC_COST[spec] ?: return
        val settings = p.settings
        val victim = p.properties.combatPulse.getVictim() as? Entity
        val wielding = p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id
        if (wielding == spec && spec != main) {
            if (victim == null || settings.specialEnergy < cost) {
                if (bot.rewear(main, EquipmentContainer.SLOT_WEAPON)) bot.memory.remove("shield")?.let { bot.rewear(it as Int, EquipmentContainer.SLOT_SHIELD) }
                victim?.let { p.attack(it) }
            } else if (!settings.isSpecialToggled) settings.isSpecialToggled = true
            return
        }
        if (victim == null || settings.specialEnergy < cost || settings.isSpecialToggled) return
        if (wielding != spec && !p.inventory.containsItem(Item(spec))) return
        val timed = victim is Player && knows(bot, Trick.TIMED_SPEC)
        if (timed) { if (!opens(bot, spec, victim as Player)) return }
        else {
            val hurt = victim.skills.lifepoints < victim.skills.maximumLifepoints * 0.6
            if (Random.nextInt(if (hurt) 3 else 10) != 0) return
        }
        if (wielding != spec) {
            p.equipment.get(EquipmentContainer.SLOT_SHIELD)?.let { if (Gear.twoHanded(spec)) bot.memory["shield"] = it.id }
            // Wield refuses a bot the quests its kit asks (Lost City for a dragon dagger): the levels for it are enough. The bar
            // stays off unless the weapon is in hand, or it went on with the main in hand and stayed on
            if (!Gear.levelsFor(p, spec) || !bot.rewear(spec, EquipmentContainer.SLOT_WEAPON)) {
                bot.memory.remove("shield")
                return
            }
        }
        settings.isSpecialToggled = true
        count(bot, "specials")
        p.attack(victim)
        // the maul's goes out on the bar's click, on top of the swing before it
        if (timed && spec == Gear.GMAUL && gap(p.location, victim.location) == 1) content.interfaces.CombatTabInterface.instantSpec(p)
    }

    /** Whether now is the moment for [spec] at [foe]. */
    private fun opens(bot: MinigameBot, spec: Int, foe: Player): Boolean {
        val p = bot.player
        val style = if (spec == Gear.MSB || spec == Gear.DARK_BOW) Style.RANGED else Style.MELEE
        val wait = wait(p)
        if (if (spec == Gear.GMAUL) wait == 0 else wait > 1) return false
        if (style == Style.MELEE && gap(p.location, foe.location) != 1) return false
        val hp = foe.skills.lifepoints
        val into = protecting(foe) == style
        if (hp <= hardest(p, style) * (FINISH[spec] ?: 1.2) * (if (into) 0.6 else 1.0)) return true
        // a full bar is energy going to waste: one to open with, that leaves enough for the finish, sooner with no prayer up
        return p.settings.specialEnergy == 100 && (bot.memory["pvp:open"] == true || Random.nextInt(if (into) 10 else 2) == 0)
    }

    /** True once the bot has nothing left to eat and is nearly dead, if it is the kind to save itself. */
    fun beaten(bot: MinigameBot, vararg foods: Int): Boolean {
        if (bot.profile.competence.ordinal < Competence.SKILLED.ordinal) return false
        return bot.hp < bot.maxHp * 0.25 && foods.none { bot.player.inventory.containsItem(Item(it)) }
    }

    /** Whether this bot prays at all: nearly every good player did, and many new ones never touched the book. */
    fun prays(bot: MinigameBot): Boolean = bot.memory.getOrPut("pvp:prays") {
        Random.nextInt(100) < when (bot.profile.competence) { Competence.NOVICE -> 25; Competence.AVERAGE -> 65; Competence.SKILLED -> 92; Competence.ELITE -> 100 }
    } as Boolean

    /** The last few swings the bot saw [foe] make, latest last. */
    private class Seen(val foe: Player) { var next = 0; val swings = ArrayDeque<Style>() }

    /**
     * The style [threat]'s next swing comes in. A prayer counts when a swing goes out, not when it lands, so it has to be up
     * before: most go by the weapon in the foe's hand; one that reads its foe ([Trick.READ]) also sees that a blade out
     * of reach is no danger while the foe has been shooting or casting, and that a foe who has changed style every swing will again.
     */
    fun expect(bot: MinigameBot, threat: Player): Style {
        val now = styleOf(threat)
        val seen = (bot.memory["pvp:swings"] as? Seen)?.takeIf { it.foe === threat } ?: Seen(threat).also { bot.memory["pvp:swings"] = it; it.next = threat.properties.combatPulse.getNextAttack() }
        val next = threat.properties.combatPulse.getNextAttack()
        // its attack timer starting again is its swing; food pushes it back by three at most
        if (next - seen.next > 3) { seen.swings.addLast(now); if (seen.swings.size > 6) seen.swings.removeFirst() }
        seen.next = next
        val s = seen.swings
        if (s.isEmpty() || !knows(bot, Trick.READ)) return now
        if (now == Style.MELEE && gap(threat.location, bot.player.location) > if (held(threat) > 0) 1 else 4) s.lastOrNull { it != Style.MELEE }?.let { return it }
        val changes = s.zipWithNext().count { (a, b) -> a != b }
        if (s.size >= 4 && changes == s.size - 1 && now == s.last() && wait(threat) <= 2) return s[s.size - 2]
        return now
    }

    /**
     * Prayers for a fight with [threat] (null: none, everything off to save points). Protection against the style
     * [threat] is expected to hit with next ([expect]) comes up after the bot's noticing delay and follows a change of style after the same delay;
     * the skilled keep their own style's boost on as well. Call it every tick: it only acts when something changes.
     */
    fun pray(bot: MinigameBot, threat: Player?) {
        val p = bot.player
        if (threat == null || !prays(bot) || p.skills.prayerPoints <= 0) {
            if (bot.memory.remove("pvp:praying") != null) p.prayer.reset()
            bot.memory.remove("pvp:seen")
            bot.memory["pvp:threat"] = threat
            return
        }
        bot.memory["pvp:praying"] = true
        bot.memory["pvp:threat"] = threat
        val style = expect(bot, threat)
        if (bot.memory["pvp:seen"] != style) {
            bot.memory["pvp:seen"] = style
            val delay = when (bot.profile.competence) { Competence.NOVICE -> 8..16; Competence.AVERAGE -> 4..9; Competence.SKILLED -> 2..4; Competence.ELITE -> 0..1 }
            bot.memory["pvp:prayAt"] = bot.now + delay.random()
        }
        if (bot.now >= (bot.memory["pvp:prayAt"] as? Int ?: 0)) raise(bot, style)
    }

    /** Protection from [style] and, for the skilled, the boost of the bot's own, all else of the kind off: against a creature too, whose style never changes. */
    fun raise(bot: MinigameBot, style: Style) {
        val p = bot.player
        if (!prays(bot) || p.skills.prayerPoints <= 0) return
        bot.memory["pvp:praying"] = true
        val level = p.skills.getStaticLevel(Skills.PRAYER)
        val want = ArrayList<PrayerType>()
        if (level >= style.protect.level) want.add(style.protect)
        if (bot.profile.competence.ordinal >= Competence.SKILLED.ordinal) want.addAll(when (kit(bot)) {
            Style.RANGED -> listOf(PrayerType.EAGLE_EYE)
            Style.MAGIC -> listOf(PrayerType.MYSTIC_MIGHT)
            Style.MELEE -> listOf(PrayerType.ULTIMATE_STRENGTH, PrayerType.INCREDIBLE_REFLEXES)
        }.filter { level >= it.level })
        for (s in Style.values()) if (s.protect !in want && p.prayer.get(s.protect)) p.prayer.toggle(s.protect)
        for (t in want) if (!p.prayer.get(t)) p.prayer.toggle(t)
    }

    /**
     * One decision of a plain fight, for games with nothing cleverer to do at that moment: stay alive, pray, pick a
     * target from [foes] and fight it. True if the bot fought or ate; false when there was nobody to fight (prayers go
     * off), so the game's brain can do something else. A game that knows more narrows the target to its [picks] of them.
     */
    fun fight(bot: MinigameBot, foes: Collection<Player>, allies: Collection<MinigameBot> = emptyList(), vararg foods: Int = Gear.FOOD, picks: Collection<Player> = foes): Boolean {
        if (Footwork.isAway(bot) && target(bot) in foes) { pray(bot, target(bot)); return true }
        if (sustain(bot, *foods)) return true
        val foe = choose(bot, picks, allies)
        pray(bot, attackers(bot, foes).firstOrNull() ?: foe?.takeIf { it.properties.combatPulse.getVictim() === bot.player })
        if (foe == null) { bot.memory.remove("pvp:target"); return false }
        engage(bot, foe)
        if (!Footwork.breakOff(bot, foe, *foods)) Footwork.spread(bot, foes)
        return true
    }
}

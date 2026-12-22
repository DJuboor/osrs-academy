package platform.bots.minigames

import core.game.container.impl.EquipmentContainer
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.combat.spell.MagicSpell
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import kotlin.random.Random

/**
 * How a bot in its own gear fights another player, in every game that lets it (Castle Wars, Bounty Hunter, Clan Wars
 * and its free-for-all arenas, Fist of Guthix, the Duel Arena): one model of a 2009 player, so the games differ in
 * their rules and tactics and not in how well anyone can fight.
 *
 * A bot fights with the kit it wears ([kit]): a mage casts from its book with the runes it carries, a ranger shoots,
 * a meleer swings. It never changes style without changing weapon. What separates a novice from an elite player is
 * [Competence], and it shows in five places:
 * - whom it picks ([choose]): a novice hits whoever is nearest and stays on them; an average player turns on whoever
 *   is hitting it; a skilled one piles whoever its side is already on and goes for the hurt; an elite one also leaves
 *   a target who is praying against it for one who is not.
 * - prayer ([pray]): many novices never pray; the rest protect against whoever is hitting them after a delay that
 *   shortens with skill (a novice takes several hits to notice a change, an elite player a tick), and the skilled
 *   keep a boost up for their own style.
 * - eating ([sustain]): the threshold is the competence's; a novice often eats too late and an elite one eats and
 *   keeps the fight going.
 * - specials ([MinigameBot.specials]), which the controller already runs each tick.
 * - nerve ([beaten]): out of food and nearly dead, the skilled back off where a novice fights to the death.
 */
object Pvp {
    enum class Style(val protect: PrayerType) {
        MELEE(PrayerType.PROTECT_FROM_MELEE), RANGED(PrayerType.PROTECT_FROM_MISSILES), MAGIC(PrayerType.PROTECT_FROM_MAGIC)
    }

    /** ancient spells best first: ice and blood barrage, blitz, burst, rush */
    private val ANCIENT = intArrayOf(3, 7, 1, 5, 2, 6, 0, 4)
    /** standard spells best first: fire and water wave, blast, bolt, strike */
    private val MODERN = intArrayOf(55, 48, 38, 27, 20, 14, 8, 4)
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

    /** Attacks [foe] with the bot's kit and keeps at it: a mage casts spell by spell, as a player clicks them. */
    fun engage(bot: MinigameBot, foe: Player) {
        platform.rl.Seats.shadow(bot, foe) // a measuring world's shadow seat (rl_seats_shadow), nothing here changed by it
        val p = bot.player
        bot.memory["pvp:target"] = foe
        bot.task = "fighting ${foe.username}"
        p.settings.isRunToggled = true
        if (kit(bot) == Style.MAGIC && cast(bot, foe)) return
        if (p.properties.combatPulse.getVictim() !== foe || !p.properties.combatPulse.isAttacking) bot.attack(foe)
    }

    /** The mage's best spell at [foe], a player or a creature; false when it has the runes or the level for none: then the staff, as a mage with an empty pouch did. */
    fun cast(bot: MinigameBot, foe: Entity): Boolean {
        val p = bot.player
        val book = if (p.spellBookManager.spellBook == SpellBook.ANCIENT.interfaceId) SpellBook.ANCIENT else SpellBook.MODERN
        val spell = (if (book == SpellBook.ANCIENT) ANCIENT else MODERN).firstOrNull { (book.getSpell(it) as? CombatSpell)?.meetsRequirements(p, false, false) == true } ?: return false
        Route.stop(bot)
        MagicSpell.castSpell(p, book, spell, foe) // false while the last cast's delay runs: the next decision tries again
        return true
    }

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
     * Eats when low (the competence's threshold) from [foods]. True if the bot ate and has lost its turn to it; an
     * elite player eats and still acts, and a novice now and then forgets to eat at all until it is nearly dead.
     */
    fun sustain(bot: MinigameBot, vararg foods: Int): Boolean {
        val c = bot.profile.competence
        if (c == Competence.NOVICE && bot.hp > bot.maxHp * 0.15 && Random.nextInt(3) == 0) return false
        if (!bot.eatIfLow(*foods)) return false
        return c != Competence.ELITE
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

    /**
     * Prayers for a fight with [threat] (null: none, everything off to save points). Protection against the style
     * [threat] hits with comes up after the bot's noticing delay and follows a change of style after the same delay;
     * the skilled keep their own style's boost on as well. Call it every tick: it only acts when something changes.
     */
    fun pray(bot: MinigameBot, threat: Player?) {
        val p = bot.player
        if (threat == null || !prays(bot) || p.skills.prayerPoints <= 0) {
            if (bot.memory.remove("pvp:praying") != null) p.prayer.reset()
            bot.memory.remove("pvp:seen")
            return
        }
        bot.memory["pvp:praying"] = true
        val style = styleOf(threat)
        if (bot.memory["pvp:seen"] != style) {
            bot.memory["pvp:seen"] = style
            val delay = when (bot.profile.competence) { Competence.NOVICE -> 8..16; Competence.AVERAGE -> 4..9; Competence.SKILLED -> 2..4; Competence.ELITE -> 0..1 }
            bot.memory["pvp:prayAt"] = bot.now + delay.random()
        }
        if (bot.now < (bot.memory["pvp:prayAt"] as? Int ?: 0)) return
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
     * off), so the game's brain can do something else.
     */
    fun fight(bot: MinigameBot, foes: Collection<Player>, allies: Collection<MinigameBot> = emptyList(), vararg foods: Int = Gear.FOOD): Boolean {
        if (sustain(bot, *foods)) return true
        val foe = choose(bot, foes, allies)
        pray(bot, attackers(bot, foes).firstOrNull() ?: foe?.takeIf { it.properties.combatPulse.getVictim() === bot.player })
        if (foe == null) { bot.memory.remove("pvp:target"); return false }
        engage(bot, foe)
        return true
    }
}

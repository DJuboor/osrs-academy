package platform.bots.minigames

import core.game.container.impl.EquipmentContainer
import core.game.node.entity.Entity
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.combat.spell.MagicSpell
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import kotlin.random.Random

/**
 * The fixed fighter the RL environments' scripted opponents play ([platform.rl.Scripted]): one weapon, prayer against the
 * weapon in the foe's hand, food at a set threshold, a special now and then. The kernel copies it tick for tick
 * (KernelGoldenTest's scripted duels), and measured results stand on it, so it stays as it is; the game's own bots
 * fight with [Pvp].
 */
object PlainFighter {
    /** ancient spells best first: ice and blood barrage, blitz, burst, rush */
    private val ANCIENT = intArrayOf(3, 7, 1, 5, 2, 6, 0, 4)
    /** standard spells best first: fire and water wave, blast, bolt, strike */
    private val MODERN = intArrayOf(55, 48, 38, 27, 20, 14, 8, 4)

    /** Its spec switch, once a tick. */
    fun specials(bot: MinigameBot) {
        val player = bot.player; val memory = bot.memory
        val spec = player.getAttribute(Gear.SPEC, 0)
        if (spec == 0 || content.minigame.castlewars.CastleWarsGame.carrying(player) != null) return
        if (platform.rl.Seats.driven(player)) return // a seated bot's specials are its policy's
        val main = player.getAttribute(Gear.MAIN, 0)
        val cost = Gear.SPEC_COST[spec] ?: return
        val settings = player.settings
        val victim = player.properties.combatPulse.getVictim() as? Entity
        val wielding = player.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id
        if (wielding == spec && spec != main) {
            if (victim == null || settings.specialEnergy < cost) {
                if (bot.rewear(main, EquipmentContainer.SLOT_WEAPON)) memory.remove("shield")?.let { bot.rewear(it as Int, EquipmentContainer.SLOT_SHIELD) }
                victim?.let { player.attack(it) }
            } else if (!settings.isSpecialToggled) settings.isSpecialToggled = true
            return
        }
        if (victim == null || settings.specialEnergy < cost || settings.isSpecialToggled) return
        if (wielding != spec && !player.inventory.containsItem(Item(spec))) return
        val hurt = victim.skills.lifepoints < victim.skills.maximumLifepoints * 0.6
        if (Random.nextInt(if (hurt) 3 else 10) != 0) return
        if (wielding != spec) {
            player.equipment.get(EquipmentContainer.SLOT_SHIELD)?.let { if (Gear.twoHanded(spec)) memory["shield"] = it.id }
            // Wield answers true when it refuses too (its message sent): the bar stays off unless the weapon is in hand, or
            // it went on with the main in hand and stayed on
            if (!bot.wield(spec) || player.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id != spec) {
                memory.remove("shield")
                return
            }
        }
        settings.isSpecialToggled = true
        player.attack(victim)
    }

    /** Attacks [foe] with the bot's kit and keeps at it: a mage casts spell by spell. */
    fun engage(bot: MinigameBot, foe: Player) {
        val p = bot.player
        bot.memory["pvp:target"] = foe
        bot.task = "fighting ${foe.username}"
        p.settings.isRunToggled = true
        if (Pvp.kit(bot) == Pvp.Style.MAGIC && Pvp.staffed(p)) {
            val book = if (p.spellBookManager.spellBook == SpellBook.ANCIENT.interfaceId) SpellBook.ANCIENT else SpellBook.MODERN
            val spell = (if (book == SpellBook.ANCIENT) ANCIENT else MODERN).firstOrNull { (book.getSpell(it) as? CombatSpell)?.meetsRequirements(p, false, false) == true }
            if (spell != null) {
                Route.stop(bot)
                MagicSpell.castSpell(p, book, spell, foe) // false while the last cast's delay runs: the next decision tries again
                return
            }
            // out of runes: the staff, as a mage with an empty pouch did
        }
        if (p.properties.combatPulse.getVictim() !== foe || !p.properties.combatPulse.isAttacking) bot.attack(foe)
    }

    /** Eats when under the competence's threshold; true if that took its turn. */
    fun sustain(bot: MinigameBot, vararg foods: Int): Boolean {
        val c = bot.profile.competence
        if (c == Competence.NOVICE && bot.hp > bot.maxHp * 0.15 && Random.nextInt(3) == 0) return false
        if (!bot.eatIfLow(*foods)) return false
        return c != Competence.ELITE
    }

    /** Whether this bot prays at all, by its competence. */
    fun prays(bot: MinigameBot): Boolean = bot.memory.getOrPut("pvp:prays") {
        Random.nextInt(100) < when (bot.profile.competence) { Competence.NOVICE -> 25; Competence.AVERAGE -> 65; Competence.SKILLED -> 92; Competence.ELITE -> 100 }
    } as Boolean

    /** Protection against the style [threat] hits with, after the competence's delay, and the skilled's own boost. */
    fun pray(bot: MinigameBot, threat: Player?) {
        val p = bot.player
        if (threat == null || !prays(bot) || p.skills.prayerPoints <= 0) {
            if (bot.memory.remove("pvp:praying") != null) p.prayer.reset()
            bot.memory.remove("pvp:seen")
            return
        }
        bot.memory["pvp:praying"] = true
        val style = Pvp.styleOf(threat)
        if (bot.memory["pvp:seen"] != style) {
            bot.memory["pvp:seen"] = style
            val delay = when (bot.profile.competence) { Competence.NOVICE -> 8..16; Competence.AVERAGE -> 4..9; Competence.SKILLED -> 2..4; Competence.ELITE -> 0..1 }
            bot.memory["pvp:prayAt"] = bot.now + delay.random()
        }
        if (bot.now < (bot.memory["pvp:prayAt"] as? Int ?: 0)) return
        val level = p.skills.getStaticLevel(Skills.PRAYER)
        val want = ArrayList<PrayerType>()
        if (level >= style.protect.level) want.add(style.protect)
        if (bot.profile.competence.ordinal >= Competence.SKILLED.ordinal) want.addAll(when (Pvp.kit(bot)) {
            Pvp.Style.RANGED -> listOf(PrayerType.EAGLE_EYE)
            Pvp.Style.MAGIC -> listOf(PrayerType.MYSTIC_MIGHT)
            Pvp.Style.MELEE -> listOf(PrayerType.ULTIMATE_STRENGTH, PrayerType.INCREDIBLE_REFLEXES)
        }.filter { level >= it.level })
        for (s in Pvp.Style.values()) if (s.protect !in want && p.prayer.get(s.protect)) p.prayer.toggle(s.protect)
        for (t in want) if (!p.prayer.get(t)) p.prayer.toggle(t)
    }
}

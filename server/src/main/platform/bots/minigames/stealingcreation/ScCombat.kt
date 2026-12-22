package platform.bots.minigames.stealingcreation

import content.minigame.stealingcreation.StealingCreation.Kind
import content.minigame.stealingcreation.StealingCreationGame
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Pvp
import java.util.WeakHashMap
import kotlin.random.Random

/** How a bot fights: the account's style, from its levels. */
enum class ScStyle { MELEE, RANGED, MAGIC }

/**
 * Fighting in the arena the way players did: sizing a fight up before starting it (combat level, clay gear, hitpoints,
 * and who else is about on both sides), fighting back when hit instead of carrying on with the errand, running home
 * when it goes badly, and piling onto the target a teammate has called. The fighting itself is the shared fighter's
 * ([Pvp]: the attack by the kit in hand, a mage's spells from its book with the arena's runes, prayers and eating by
 * the bot's competence), so a bot fights here as well as it does in any other game and no better. Nobody swings a staff
 * or an empty bow: a mage or an archer with nothing to fire is out of the fight until it has more ([armed]).
 */
object ScCombat {
    val WEAPONS = listOf(Kind.SCIMITAR, Kind.WARHAMMER, Kind.DAGGER, Kind.BOW, Kind.STAFF)
    val ARMOUR = listOf(Kind.PLATEBODY, Kind.PLATELEGS, Kind.HELM, Kind.LEATHER_BODY, Kind.CHAPS, Kind.COIF, Kind.HAT, Kind.ROBE_TOP, Kind.ROBE_BOTTOM)

    /** the arena's ticks a hit counts as "being attacked" */
    private const val HIT_MEMORY = 12

    fun style(bot: MinigameBot): ScStyle {
        val melee = (bot.level(Skills.ATTACK) + bot.level(Skills.STRENGTH)) / 2
        val r = bot.level(Skills.RANGE); val m = bot.level(Skills.MAGIC)
        return when { m > melee && m >= r -> ScStyle.MAGIC; r > melee -> ScStyle.RANGED; else -> ScStyle.MELEE }
    }

    // ---- sizing a fight up ------------------------------------------------------------------------------------------

    /** What a player is worth in a fight: combat level, scaled by clay gear (a class-5 weapon and armour nearly doubles it) and hitpoints left. */
    fun power(p: Player): Double {
        val cb = p.properties.currentCombatLevel.toDouble()
        var gear = 0
        for (item in p.equipment.toArray()) {
            val (k, c) = Kind.of(item?.id ?: continue) ?: continue
            gear += if (k in WEAPONS) 2 * c else if (k in ARMOUR) c else 0
        }
        val hp = p.skills.lifepoints.toDouble() / p.skills.maximumLifepoints.coerceAtLeast(1)
        return cb * (0.6 + gear.coerceAtMost(25) / 25.0 * 0.8) * (0.35 + 0.65 * hp)
    }

    /** Our strength around us over theirs around [foe]: everyone in the open within eight tiles. Above 1 we should win. */
    fun odds(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team, foe: Player): Double {
        val p = bot.player
        val food = (1..5).sumOf { p.inventory.getAmount(Kind.FOOD.item(it)) }
        var ours = power(p) * (1.0 + 0.05 * food.coerceAtMost(5))
        var theirs = 0.0
        for (o in game.players) {
            if (!o.isActive || game.teamAt(o.location) != null) continue
            if (game.teamOf(o) == team) { if (o !== p && o.location.withinDistance(p.location, 8)) ours += power(o) }
            else if (o === foe || o.location.withinDistance(foe.location, 8)) theirs += power(o)
        }
        return ours / theirs.coerceAtLeast(1.0)
    }

    /** Holds a weapon and what it fires: runes for one spell of its book, or an arrow. */
    fun armed(bot: MinigameBot): Boolean {
        val p = bot.player
        if (!ScBrains.hasWeapon(p)) return false
        return when (Pvp.kit(p)) {
            Pvp.Style.MELEE -> true
            Pvp.Style.RANGED -> p.equipment.get(EquipmentContainer.SLOT_ARROWS) != null
            Pvp.Style.MAGIC -> {
                val book = if (p.spellBookManager.spellBook == SpellBook.ANCIENT.interfaceId) SpellBook.ANCIENT else SpellBook.MODERN
                p.inventory.containsItem(Item(Kind.ELEMENTAL_RUNES.first)) && p.inventory.containsItem(Item(Kind.CATALYTIC_RUNES.first)) &&
                    Pvp.SPELLS.getValue(book).any { (book.getSpell(it) as? CombatSpell)?.meetsRequirements(p, false, false) == true }
            }
        }
    }

    // ---- being attacked ---------------------------------------------------------------------------------------------

    /** The enemies who hit the bot lately, read off its impact log (every style lands there), and anyone swinging at it now. */
    fun attackers(bot: MinigameBot, game: StealingCreationGame): List<Player> {
        val p = bot.player
        @Suppress("UNCHECKED_CAST")
        val seen = bot.memory.getOrPut("hitsSeen") { HashMap<Int, Int>() } as HashMap<Int, Int>
        @Suppress("UNCHECKED_CAST")
        val lastHit = bot.memory.getOrPut("hitBy") { HashMap<Int, Int>() } as HashMap<Int, Int>
        for ((uid, total) in p.impactHandler.playerImpactLog) {
            if (total > (seen[uid] ?: 0)) { seen[uid] = total; lastHit[uid] = bot.now }
        }
        val team = game.teamOf(p)
        return game.players.filter { o ->
            o.isActive && game.teamOf(o) != team && game.teamAt(o.location) == null && o.location.withinDistance(p.location, 15) &&
                ((lastHit[o.details.uid] ?: -99) >= bot.now - HIT_MEMORY || o.properties.combatPulse.getVictim() === p)
        }
    }

    /**
     * The fight comes first: a bot under attack, or in a fight, fights or runs and does nothing else. It keeps on a
     * target it has, answers someone hitting it if the odds allow (a skiller only if it is the stronger), and runs home
     * through its force field when the fight turns or it has no food left to stay in it. True if it dealt with a fight.
     */
    fun respond(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team): Boolean {
        val p = bot.player
        val fleeing = bot.memory["fleeUntil"] as? Int
        if (fleeing != null) {
            if (bot.now < fleeing && game.teamAt(p.location) != team) { runHome(bot, game, team); return true }
            bot.memory.remove("fleeUntil")
            p.properties.isRetaliating = true
        }
        if (game.teamAt(p.location) != null) { Pvp.pray(bot, null); return false }
        val hitters = attackers(bot, game)
        // prayers against whoever is on it, by its skill (off again when nobody is)
        Pvp.pray(bot, hitters.minByOrNull { it.location.getDistance(p.location) })
        val current = (p.properties.combatPulse.getVictim() ?: bot.memory["target"]) as? Player
        val target = current?.takeIf { it.isActive && game.teamOf(it) != null && game.teamOf(it) != team && game.teamAt(it.location) == null && it.location.withinDistance(p.location, 16) && !shunned(bot, it) }
        if (target == null) bot.memory.remove("target")
        val foe = target ?: hitters.filter { !shunned(bot, it) }.minByOrNull { it.location.getDistance(p.location) } ?: return false
        val odds = odds(bot, game, team, foe)
        val food = (1..5).sumOf { p.inventory.getAmount(Kind.FOOD.item(it)) }
        val hp = bot.hp.toDouble() / bot.maxHp
        val losing = odds < 0.55 || (hp < 0.5 && odds < 0.9) || (hp < bot.profile.competence.eatAt && food == 0)
        val timid = StealingCreationBots.role(bot) in setOf(ScRole.SKILLER, ScRole.SUPPLIER, ScRole.PICKPOCKET) && target == null && odds < 1.2
        // bare hands win nothing here, nor a staff without runes: a bot with no weapon yet leaves a fight to those who have one, whoever started it
        // (two of them once punched each other for seven minutes)
        val unarmed = !armed(bot)
        if (unarmed && target != null && hitters.isEmpty()) { bot.memory.remove("target"); p.properties.combatPulse.stop(); return false }
        if (hitters.isNotEmpty() && (losing || timid || unarmed)) { flee(bot, game, team); return true }
        if (target == null && odds < 0.75) { flee(bot, game, team); return true }
        engage(bot, game, team, foe)
        return true
    }

    /** Runs for home: no more swinging back, run on, through the force field, for a while or until it is in. */
    fun flee(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team) {
        val p = bot.player
        bot.memory["fleeUntil"] = bot.now + Random.nextInt(15, 35)
        ScBrains.raided(bot, game)
        bot.memory.remove("target")
        p.properties.isRetaliating = false
        p.properties.combatPulse.stop()
        p.settings.isRunToggled = true
        if (Random.nextInt(5) == 0) bot.say(listOf("run", "nope", "omg", "help", "too many", "brb food").random())
        runHome(bot, game, team)
    }

    private fun runHome(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team) {
        bot.task = "fleeing home"
        if (bot.player.walkingQueue.isMoving && !ScBrains.atField(bot, game, team)) return
        ScBrains.goHome(bot, game, team)
    }

    // ---- fighting ---------------------------------------------------------------------------------------------------

    /** ticks a bot keeps at a target it is not hurting, and then leaves that target alone */
    private const val STALE = 60
    private const val SHUN = 150

    /**
     * True once the bot has been on [foe] for [STALE] ticks without [foe] losing a hitpoint (they stand behind a
     * barrier, across a wall or in a fog bank): three fighters once stood at one walled-in gatherer until the game
     * ended. [foe] is then left alone for [SHUN] ticks ([shunned]).
     */
    private fun stale(bot: MinigameBot, foe: Player): Boolean {
        val hp = foe.skills.lifepoints
        @Suppress("UNCHECKED_CAST")
        val seen = bot.memory["progress"] as? Triple<Player, Int, Int>
        if (seen == null || seen.first !== foe || hp < seen.second) { bot.memory["progress"] = Triple(foe, hp, bot.now); return false }
        if (bot.now - seen.third < STALE) return false
        bot.memory.remove("progress")
        bot.memory["shun"] = foe to bot.now + SHUN
        return true
    }

    @Suppress("UNCHECKED_CAST")
    fun shunned(bot: MinigameBot, foe: Player) = (bot.memory["shun"] as? Pair<Player, Int>)?.let { it.first === foe && bot.now < it.second } == true

    /** Attacks [foe] in the bot's style, calls it for the team, and keeps at it while that gets anywhere. */
    fun engage(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team, foe: Player) {
        if (stale(bot, foe)) { bot.memory.remove("target"); bot.player.properties.combatPulse.stop(); return }
        bot.memory["target"] = foe
        call(game, team, foe, bot.now)
        Pvp.engage(bot, foe) // the one shared fighter (rule A1): it casts, shoots or swings with the clay kit it holds
    }

    // ---- the team's target ------------------------------------------------------------------------------------------

    private val calls = WeakHashMap<StealingCreationGame, HashMap<StealingCreationGame.Team, Pair<Player, Int>>>()

    private fun call(game: StealingCreationGame, team: StealingCreationGame.Team, foe: Player, now: Int) {
        calls.getOrPut(game) { HashMap() }[team] = foe to now
    }

    /** Whether [bot] looks up at a teammate's call this time: a novice hunts on its own. */
    private fun heeds(bot: MinigameBot) = Random.nextInt(100) < when (bot.profile.competence) { Competence.NOVICE -> 20; Competence.AVERAGE -> 65; Competence.SKILLED -> 90; Competence.ELITE -> 100 }

    /** The enemy a teammate is fighting (called in the last twenty ticks), if still in the open and within [range] of the bot. */
    fun called(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team, range: Int): Player? {
        val (foe, at) = calls[game]?.get(team) ?: return null
        if (bot.now - at > 20 || !foe.isActive || game.teamOf(foe) == null || game.teamAt(foe.location) != null) return null
        return foe.takeIf { it.location.withinDistance(bot.player.location, range) }
    }

    /**
     * The fight a hunting bot picks: the called target if one is near, else the enemy in the open it most fancies
     * (weak, hurt, carrying clay, close), if the odds say yes. Out of the fog, out of the bases.
     */
    fun pickTarget(bot: MinigameBot, game: StealingCreationGame, team: StealingCreationGame.Team, range: Int): Player? {
        val p = bot.player
        if (heeds(bot)) called(bot, game, team, range + 6)?.let { if (!shunned(bot, it) && odds(bot, game, team, it) >= 0.7) return it }
        return game.players.filter { o ->
            game.teamOf(o) != team && o.isActive && game.teamAt(o.location) == null && !game.inFog(o.location) && o.location.withinDistance(p.location, range) && !shunned(bot, o)
        }.map { it to odds(bot, game, team, it) }
            .filter { (o, odds) -> odds >= 1.25 - 0.5 * bot.profile.aggression || o.location.withinDistance(p.location, 2) && odds >= 1.0 }
            .maxByOrNull { (o, odds) -> odds * 10 - o.location.getDistance(p.location) + (if (o.inventory.freeSlots() < 24) 5 else 0) }?.first
    }
}

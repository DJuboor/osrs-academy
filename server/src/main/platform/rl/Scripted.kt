package platform.rl

import content.minigame.duel.DuelRule
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.skill.Skills
import org.rs09.consts.Items
import platform.agent.ToolError
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.PlainFighter
import platform.bots.minigames.duel.DuelArenaBots
import platform.bots.minigames.duel.DuelRole

/**
 * A duel pair's scripted side (the minigame bots' many levels, kits and styles as opponents): one
 * player of an env_reset set that the server plays itself, as a Duel Arena bot fights a duel, while its partner learns.
 *
 * Its kit is the Duel Arena crowd's, drawn per episode: a role (main, pure, tank, ranger, or mage) of the ones the task's
 * rules leave a weapon for, levels from one of the crowd's bands, the gear tier those levels wear in that style (Gear),
 * the role's food, and a competence. Each step it fights as [PlainFighter] does (fixed, so what is measured against it stays comparable):
 * its spec switch, prayer against the foe's style at its competence's quickness, food at its competence's threshold,
 * and its kit's attack once its reaction time has passed. It never forfeits: a fight here ends by a death or the budget.
 * The actions env_step sends for it are ignored.
 */
object Scripted {
    /** What env_reset asked for a scripted player: a fixed competence and role, or null for one drawn each episode;
     *  [maxed]: 99 in every combat stat (70 Prayer) and the top tier's gear, as the live world's residents duel the
     *  champions (Rook and Thorn: 99 Attack, Strength, Defence and Hitpoints, a dragon longsword or
     *  battleaxe), instead of one of the crowd's level bands. */
    class Spec(val competence: Competence?, val role: DuelRole?, val maxed: Boolean = false)

    /** A maxed fighter's levels ([Spec.maxed]). */
    private val MAXED = mapOf(Skills.ATTACK to 99, Skills.STRENGTH to 99, Skills.DEFENCE to 99, Skills.HITPOINTS to 99, Skills.RANGE to 99,
        Skills.MAGIC to 99, Skills.PRAYER to 70)

    /** One episode's scripted fighter: its brain over the player, and the build its side of the fight is counted by
     *  (its own food, no potions), so its share left is its own. */
    class Fighter(val bot: MinigameBot, val role: DuelRole, val build: Duel.Build) {
        fun info(): Map<String, Any?> = linkedMapOf("competence" to bot.profile.competence.name.lowercase(), "role" to role.name.lowercase(),
            "tier" to bot.profile.gearTier, "combat" to bot.player.properties.currentCombatLevel, "weapon" to bot.player.equipment[EquipmentContainer.SLOT_WEAPON]?.name)
    }

    /** Competences an episode draws: all four, weighted toward the stronger (the crowd's own mix is mostly novice and average). */
    val COMPETENCES = listOf(Competence.NOVICE to 15, Competence.AVERAGE to 25, Competence.SKILLED to 30, Competence.ELITE to 30)

    /** The crowd's roles and weights, a mage beside them as often as a ranger. */
    private val ROLES = DuelArenaBots.ROLES.weights + (DuelRole.MAGE to 20)

    /** The roles [rules] leave a weapon for: melee roles unless melee is off, a ranger unless ranged is, a mage unless magic is. */
    fun roles(rules: Array<DuelRule>): List<Pair<DuelRole, Int>> = ROLES.filter { (r, _) ->
        when (r) {
            DuelRole.RANGER -> DuelRule.NO_RANGE !in rules
            DuelRole.MAGE -> DuelRule.NO_MAGIC !in rules
            else -> DuelRule.NO_MELEE !in rules
        }
    }

    /** env_reset's `scripted` entry: null or false for a player the env steps, true or {competence, role, maxed} for a scripted one. */
    fun spec(v: Any?, task: Episodes.Task): Spec? {
        if (v == null || v == false) return null
        val m = v as? Map<*, *> ?: if (v == true) emptyMap<String, Any?>() else throw ToolError("scripted: null, true or {competence, role, maxed}")
        val c = m["competence"]?.toString()?.let { n -> Competence.values().firstOrNull { it.name.equals(n, true) } ?: throw ToolError("no competence \"$n\": novice, average, skilled, elite") }
        val r = m["role"]?.toString()?.let { n -> DuelRole.values().firstOrNull { it.name.equals(n, true) } ?: throw ToolError("no role \"$n\": main, pure, tank, ranger, mage") }
        if (r != null && roles(task.build!!.arenaRules).none { it.first == r }) throw ToolError("${task.name}'s rules leave a ${r.name.lowercase()} no weapon")
        return Spec(c, r, m["maxed"] == true)
    }

    /** Dresses [p] (its task's fixture already on it) as this episode's fighter for [spec]; on the game thread. */
    fun kit(p: Player, spec: Spec, task: Duel.Build): Fighter {
        val role = spec.role ?: platform.bots.minigames.pick(roles(task.arenaRules)) { it.second }.first
        val competence = spec.competence ?: platform.bots.minigames.pick(COMPETENCES) { it.second }.first
        val drawn = DuelArenaBots.profile(role, competence)
        val bot = MinigameBot(p, if (spec.maxed) drawn.copy(levels = MAXED, gearTier = platform.bots.minigames.Levels.tierFor(99, 99)) else drawn)
        p.equipment.clear(); p.inventory.clear(); p.prayer.reset()
        p.spellBookManager.setSpellBook(SpellBookManager.SpellBook.MODERN) // Pvp.equipMage moves a mage with an ancient staff onto Ancients
        bot.applyLevels()
        p.skills.lifepoints = p.skills.maximumLifepoints
        p.skills.prayerPoints = p.skills.getStaticLevel(Skills.PRAYER).toDouble()
        p.settings.specialEnergy = 100
        DuelArenaBots.outfit(p, role, bot.profile.gearTier)
        p.spellBookManager.update(p)
        p.appearance.sync()
        val food = Gear.FOOD.firstOrNull { p.inventory.containsItem(core.game.node.item.Item(it)) } ?: Gear.FOOD[0]
        // the karambwan as combo food it never carries: food counts only its own fish
        val build = Duel.Build("scripted", emptyMap(), listOf((0 until 14).mapNotNull { p.equipment[it]?.id }), food, p.inventory.getAmount(food),
            Items.COOKED_KARAMBWAN_3144, 0, emptyList(), emptyList(), arenaRules = task.arenaRules)
        bot.acted(0)
        return Fighter(bot, role, build)
    }

    /** One step of the fighter against [foe]; on the game thread. What it did, as Duel.act says it. */
    fun act(f: Fighter, foe: Player): String {
        val bot = f.bot
        val p = bot.player
        if (Duel.dead(p) || Duel.dead(foe)) return "the fight is over"
        PlainFighter.specials(bot)
        PlainFighter.pray(bot, foe)
        if (PlainFighter.sustain(bot, *Gear.FOOD)) { bot.acted(); return "eat" }
        if (!bot.ready()) return "noop"
        if (bot.canAttack(foe)) PlainFighter.engage(bot, foe)
        bot.acted()
        return "attack"
    }
}

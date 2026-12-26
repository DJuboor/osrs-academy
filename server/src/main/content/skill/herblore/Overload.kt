package content.skill.herblore

import content.data.Quests
import content.data.consumables.Consumables
import core.api.addItemOrDrop
import core.api.amountInInventory
import core.api.clearLogoutListener
import core.api.getDynLevel
import core.api.getStatLevel
import core.api.getTimer
import core.api.heal
import core.api.impact
import core.api.isQuestComplete
import core.api.playAudio
import core.api.registerLogoutListener
import core.api.registerTimer
import core.api.replaceSlot
import core.api.sendMessage
import core.api.setTempLevel
import core.cache.def.impl.ItemDefinition
import core.game.consumable.ConsumableEffect
import core.game.consumable.Potion
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.system.task.Pulse
import core.game.system.timer.RSTimer
import core.game.system.timer.TimerFlag
import core.game.world.update.flag.context.Animation
import core.tools.secondsToTicks
import core.tools.tick
import content.skill.MakeX
import platform.scaling.Batching
import content.skill.skillcapes.SkillcapeFunctions
import org.rs09.consts.Items
import org.rs09.consts.Sounds

/**
 * OSRS's overload (objs 14713-14716, Overload(4) to (1), new in server/tools/cache Edits.kt: the super attack's vials in
 * near-black purple). 530 has no extreme potions, so it's mixed from the supers: a torstol potion (unf) with a super
 * attack, super strength, super defence, ranging potion and magic potion all of one dose, any of them used on the unf,
 * at 96 Herblore for 1,000 XP, into an overload of that dose (Herblore makes the supers at the preset's potion_doses, so
 * an Express world mixes (4)s). It's a potion made from a herb's unfinished potion, so an action mixes a batch from a batch
 * of sets (Batching.process); its price is the ingredients' summed ([price]). Craftable only.
 *
 * Drinking is OSRS's Nightmare Zone overload: 5 hits of 10 (never below 1 hitpoint), then Attack, Strength, Defence,
 * Ranged and Magic at 5 + 15% over their levels, put back every 15 seconds for 5 minutes, after which the 50 hitpoints
 * come back. One at a time, never in the Wilderness or under 51 hitpoints. Death ends it; so do logging out and a
 * PvP area, which give the hitpoints back. All of it is behind the preset's power dial (platform.scaling.Power): off, none can
 * be mixed or drunk, and one running ends.
 */
object Overload {
    /** Overload(4), (3), (2), (1), as a Potion lists its doses. */
    @JvmField val IDS = intArrayOf(14713, 14714, 14715, 14716)
    const val LEVEL = 96
    const val XP = 1000.0
    const val TIMER = "overload"

    /** The five potions mixed into the torstol potion (unf). */
    val INGREDIENTS by lazy { listOf(Consumables.SUPER_ATTACK, Consumables.SUPER_STRENGTH, Consumables.SUPER_DEFENCE, Consumables.RANGING, Consumables.MAGIC) }
    val SKILLS = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)

    private val ANIMATION = Animation(363)

    fun id(dose: Int) = IDS[4 - dose]
    private fun ingredient(potion: Consumables, dose: Int) = potion.consumable.ids[4 - dose]
    private fun inputs(dose: Int) = listOf(Item(Items.TORSTOL_POTIONUNF_111)) + INGREDIENTS.map { Item(ingredient(it, dose)) }

    /** The dose of an ingredient's [id], or 0 for none. */
    fun doseOf(id: Int): Int = INGREDIENTS.firstNotNullOfOrNull { p -> p.consumable.ids.indexOf(id).takeIf { it >= 0 }?.let { 4 - it } } ?: 0

    /** How many overloads of [dose] [player]'s inventory makes. */
    fun makeable(player: Player, dose: Int) = inputs(dose).minOf { amountInInventory(player, it.id) }

    /** One mix of an overload of [dose]: false (with the reason said) where [player] can't. */
    fun mix(player: Player, dose: Int): Boolean {
        if (platform.scaling.Power.off(player, "An overload")) return false
        if (!isQuestComplete(player, Quests.DRUIDIC_RITUAL)) {
            sendMessage(player, "You must complete the Druidic Ritual quest before you can use Herblore.")
            return false
        }
        if (player.skills.getLevel(Skills.HERBLORE) < LEVEL) {
            sendMessage(player, "You need a Herblore level of at least $LEVEL in order to do this.")
            return false
        }
        val inputs = inputs(dose)
        Batching.ready(player, inputs)
        if (makeable(player, dose) < 1 || !player.inventory.remove(*inputs.toTypedArray())) return false
        val product = id(dose)
        player.inventory.add(Item(product))
        val sets = 1 + Batching.process(player, inputs, product, 1)
        SkillcapeFunctions.keep(player, Skills.HERBLORE, inputs.drop(1).random().id, sets) // the Herblore cape: one of the five potions back 10% of the time, each set
        player.skills.addExperience(Skills.HERBLORE, XP, true)
        sendMessage(player, "You mix the potions into the torstol potion and make an overload.")
        playAudio(player, Sounds.GRIND_2608)
        player.animate(ANIMATION)
        return true
    }

    /** Mixes [amount] overloads of [dose], one every 3 ticks as Herblore's. */
    fun make(player: Player, dose: Int, amount: Int) = player.pulseManager.run(Mixing(player, dose, amount))

    private class Mixing(private val player: Player, private val dose: Int, private var left: Int) : Pulse(1, player) {
        override fun pulse(): Boolean {
            delay = 3
            return !mix(player, dose) || --left <= 0
        }
    }

    /**
     * At startup, after the remapped values: a full overload's price is its ingredients'
     * summed, and a smaller dose its share of that, as every potion's doses are priced (platform.market.Values.evenDoses).
     */
    @JvmStatic fun price() {
        val full = inputs(4).sumOf { ItemDefinition.forId(it.id).value }
        for (dose in 1..4) ItemDefinition.forId(id(dose))?.value = maxOf(1, Math.round(full * dose / 4.0).toInt())
    }

    /** Why [player] can't drink one now, or null. */
    fun refusal(player: Player): String? = when {
        !platform.scaling.Power.on -> "The overload has no power in this world."
        content.item.PvpRules.inPvpZone(player) -> "You can't drink an overload where players fight."
        getTimer(player, TIMER) != null -> "You can only drink one overload at a time."
        player.skills.lifepoints <= 50 -> "You need more than 50 hitpoints to survive the power of overload."
        else -> null
    }

    /** Attack, Strength, Defence, Ranged and Magic up to 5 + 15% over their levels, where they're under that. */
    fun boost(player: Player) {
        for (skill in SKILLS) {
            val base = getStatLevel(player, skill)
            val boosted = base + 5 + (base * 0.15).toInt()
            if (getDynLevel(player, skill) < boosted) setTempLevel(player, skill, boosted)
        }
    }

    /** The overload's drink: refused (see [refusal]) before a dose goes; named "overload potion" in its messages, as OSRS's. */
    class Drink : Potion(IDS, Effect) {
        override fun consume(item: Item, player: Player) {
            val no = refusal(player)
            if (no != null) { sendMessage(player, no); return }
            super.consume(item, player)
        }

        override fun getFormattedName(item: Item) = "overload potion"
    }

    /** The overload [player] is under ends with their session: set as it starts, and again on the server an update takes them to. */
    fun endsAtLogout(player: Player) = registerLogoutListener(player, TIMER) { p -> (getTimer(p, TIMER) as? Active)?.end(p) }

    object Effect : ConsumableEffect() {
        override fun activate(p: Player) = registerTimer(p, Active())
    }

    /**
     * The overload running: a hit of 10 every 1.2 seconds until 5 have landed, the boost every 15 seconds, and after 5
     * minutes the hitpoints dealt come back. Seconds, not ticks, so a faster tick doesn't shorten it.
     */
    class Active : RSTimer(1, TIMER, isSoft = true, flags = arrayOf(TimerFlag.ClearOnDeath)) {
        private val hitEvery = maxOf(1, 1200 / tick)
        private val boostEvery = secondsToTicks(15)
        private val length = secondsToTicks(300)
        private var elapsed = 0
        private var hits = 0
        private var dealt = 0

        override fun onRegister(entity: Entity) {
            if (entity !is Player) return
            boost(entity)
            endsAtLogout(entity)
        }

        override fun onRemoval(entity: Entity) {
            if (entity is Player) clearLogoutListener(entity, TIMER)
        }

        override fun run(entity: Entity): Boolean {
            if (entity !is Player) return false
            if (content.item.PvpRules.inPvpZone(entity) || !platform.scaling.Power.on) { end(entity); return false } // Castle Wars too, which doesn't set the Wilderness flag
            elapsed++
            if (hits < 5 && elapsed % hitEvery == 0) {
                hits++
                val hit = minOf(10, entity.skills.lifepoints - 1)
                if (hit > 0) { impact(entity, hit); dealt += hit }
            }
            if (elapsed % boostEvery == 0) boost(entity)
            if (elapsed < length) return true
            end(entity)
            return false
        }

        /** The hitpoints it took given back, the boosted skills back at their levels (as OSRS's: none of it enters the Wilderness), and the message. */
        internal fun end(player: Player) {
            for (skill in SKILLS) if (getDynLevel(player, skill) > getStatLevel(player, skill)) setTempLevel(player, skill, getStatLevel(player, skill))
            heal(player, dealt)
            dealt = 0
            sendMessage(player, "The effects of overload have worn off.")
        }
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            // the doses' data is item_configs.json's; a super attack's other handlers, and the inert examine where the preset's power is off
            for (dose in 1..4) {
                val handlers = ItemDefinition.forId(id(dose)).handlers
                for ((k, v) in ItemDefinition.forId(ingredient(Consumables.SUPER_ATTACK, dose)).handlers) if (k !in ItemConfigParser.DATA) handlers[k] = v
                if (!platform.scaling.Power.on) handlers[ItemConfigParser.EXAMINE] = platform.scaling.Power.examine(if (dose == 1) "1 dose of overload potion." else "$dose doses of overload potion.")
            }
            onUseWith(IntType.ITEM, Items.TORSTOL_POTIONUNF_111, *INGREDIENTS.flatMap { it.consumable.ids.toList() }.toIntArray()) { player, used, with ->
                val dose = doseOf(if (used.id == Items.TORSTOL_POTIONUNF_111) with.id else used.id)
                val n = makeable(player, dose)
                if (n < 1) {
                    sendMessage(player, "You need a torstol potion (unf) and a super attack, super strength, super defence, ranging and magic potion, all of $dose dose${if (dose == 1) "" else "s"}.")
                } else if (n == 1) {
                    make(player, dose, 1)
                } else {
                    MakeX.open(player, MakeX.Menu(listOf(Item(id(dose))), all = { makeable(player, dose) }, make = { _, amount -> make(player, dose, amount) },
                        recipes = listOf(MakeX.Recipe(Skills.HERBLORE, LEVEL, inputs(dose)))))
                }
                true
            }
            on(IDS, IntType.ITEM, "empty") { player, node ->
                replaceSlot(player, node.asItem().slot, Item(Items.VIAL_229), node.asItem())
                playAudio(player, Sounds.LIQUID_2401)
                true
            }
        }
    }
}

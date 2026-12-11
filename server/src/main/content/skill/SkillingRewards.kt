package content.skill

import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import content.skill.slayer.Buy
import content.skill.slayer.Points

/**
 * The Skilling master's cosmetics: new objs added by server/tools/cache (Edits.kt NEW_OBJS, 14702-14707), sold on the
 * skilling mode's Buy tab ([SkillingRewards.BUY_LIST]); the satchel, 14708, is [Satchel].
 */
object SkillingItems {
    const val CAPE = 14702
    const val CAPE_TRIMMED = 14703
    const val HAT = 14704
    const val TOP = 14705
    const val LEGS = 14706
    const val BOOTS = 14707
}

/**
 * The Skilling master's cape: a cosmetic, no stats, a Woodcutting cape in earthy green. From [TRIM_AT] tasks done its
 * trimmed version (a gold accent) takes its place: on the next task completed, or when it is worn.
 */
object SkillingCape {
    const val TRIM_AT = 100

    fun trimmed(player: Player) = SkillingTasks.of(player).completed >= TRIM_AT

    /** The cape a player gets now. */
    fun id(player: Player) = if (trimmed(player)) SkillingItems.CAPE_TRIMMED else SkillingItems.CAPE

    /** Swaps the plain cape for the trimmed one wherever the player keeps it, once they've done [TRIM_AT] tasks. */
    fun upgrade(player: Player) {
        if (!trimmed(player)) return
        var swapped = false
        for (c in listOf(player.inventory, player.equipment, player.bank)) {
            for (slot in 0 until c.capacity()) {
                if (c.get(slot)?.id == SkillingItems.CAPE) {
                    c.replace(Item(SkillingItems.CAPE_TRIMMED), slot)
                    swapped = true
                }
            }
        }
        if (swapped) core.api.sendMessage(player, "Your Skilling master's cape gains its trim.")
    }
}

/**
 * The Gatherer's outfit: OSRS's prospector, angler and lumberjack sets in one, over the Gathering skills ([SKILLS]).
 * Each piece adds its share of the XP ([PIECES]); the whole set 2.5%. Skills.addExperience asks [bonus].
 */
object GatherersOutfit {
    val SKILLS = setOf(Skills.MINING, Skills.WOODCUTTING, Skills.FISHING, Skills.HUNTER)
    val PIECES = mapOf(SkillingItems.HAT to 0.004, SkillingItems.TOP to 0.008, SkillingItems.LEGS to 0.006, SkillingItems.BOOTS to 0.002)
    const val SET = 0.025

    /** The share of XP the worn pieces add. */
    fun share(player: Player): Double {
        val worn = PIECES.filterKeys { player.equipment.getAmount(it) > 0 }
        return if (worn.size == PIECES.size) SET else worn.values.sum()
    }

    /** The XP the outfit adds to [xp] in [skill]. */
    @JvmStatic fun bonus(player: Player, skill: Int, xp: Double): Double = if (skill in SKILLS) xp * share(player) else 0.0
}

object SkillingRewards {
    private fun item(obj: Int, name: String, text: String, cost: Int, id: (Player) -> Int = { obj }) = Buy(obj, 1, name, text, cost) { p ->
        when {
            !p.inventory.hasSpaceFor(Item(id(p))) -> "You don't have enough inventory space."
            !Points.SKILLING.spend(p, cost) -> ""
            else -> { p.inventory.add(Item(id(p))); content.system.CollectionLog.obtain(p, id(p)); null }
        }
    }

    /** The skilling mode's Buy tab: the cape and the outfit, for skilling points. */
    val BUY_LIST = listOf(
        item(SkillingItems.CAPE, "Skilling master's cape", "A cape for those who gather. It gains a trim at 100 skilling tasks.", 500) { SkillingCape.id(it) },
        item(SkillingItems.HAT, "Gatherer's hat", "+0.4% Mining, Woodcutting, Fishing and Hunter XP; 2.5% with the full outfit.", 150),
        item(SkillingItems.TOP, "Gatherer's top", "+0.8% Mining, Woodcutting, Fishing and Hunter XP; 2.5% with the full outfit.", 250),
        item(SkillingItems.LEGS, "Gatherer's legs", "+0.6% Mining, Woodcutting, Fishing and Hunter XP; 2.5% with the full outfit.", 200),
        item(SkillingItems.BOOTS, "Gatherer's boots", "+0.2% Mining, Woodcutting, Fishing and Hunter XP; 2.5% with the full outfit.", 100),
        item(Satchel.ID, "Skilling master's satchel", "Banks your task's resources as you gather, with a chance of a bonus haul. Sets into the cape.", 300),
    )

    class Listener : InteractionListener {
        override fun defineListeners() {
            // Wear: the trim, if earned, takes the plain cape's place once it's on
            onEquip(SkillingItems.CAPE) { player, _ ->
                if (SkillingCape.trimmed(player)) GameWorld.Pulser.submit(object : Pulse(1) {
                    override fun pulse(): Boolean { SkillingCape.upgrade(player); return true }
                })
                true
            }
        }
    }
}

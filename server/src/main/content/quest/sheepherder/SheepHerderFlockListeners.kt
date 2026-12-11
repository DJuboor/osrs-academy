package content.quest.sheepherder

import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.NodeUsageEvent

/**
 * academy: the flocks are spawned as the cache's wrapper NPCs (292 to 295), so the engine hands the older plugin handlers
 * the shown form, which is not the herded sheep itself. These two listeners receive the sheep and pass it on: Prod to
 * [ProdActionHandler], the poisoned feed to [SheepPoisonHandler].
 */
class SheepHerderFlockListeners : InteractionListener {
    private val shown = intArrayOf(SheepHerder.RED_SHEEP, SheepHerder.GREEN_SHEEP, SheepHerder.BLUE_SHEEP, SheepHerder.YELLOW_SHEEP)
    private val flocks = intArrayOf(SheepHerder.RED_FLOCK, SheepHerder.GREEN_FLOCK, SheepHerder.BLUE_FLOCK, SheepHerder.YELLOW_FLOCK)

    override fun defineListeners() {
        on(shown, IntType.NPC, "prod") { player, node ->
            val sheep = node as? HerderSheepNPC ?: return@on false
            ProdActionHandler().handleProd(player, sheep)
            return@on true
        }
        onUseWith(IntType.NPC, SheepHerder.POISON.id, *flocks) { player, used, with ->
            return@onUseWith SheepPoisonHandler().handle(player, NodeUsageEvent(player, 0, used, with))
        }
    }
}

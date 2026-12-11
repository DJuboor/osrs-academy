package content.skill.construction

import content.skill.construction.BuildHotspot
import core.api.animate
import core.api.curePoison
import core.api.removeTimer
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.timer.impl.Disease
import org.rs09.consts.Items

/**
 * OSRS's rejuvenation pools on the superior garden's pool space (Decoration's RESTORATION_POOL to
 * ORNATE_REJUVENATION_POOL; locs and icons are server/tools/cache's), built and upgraded as [Tiers]. Drink restores by tier: special attack; then
 * run energy; then prayer; then every lowered stat but Hitpoints; then Hitpoints, curing poison and disease too.
 */
object RejuvenationPool {
    const val FIRST = 42020
    const val LAST = 42024

    @JvmField val POOLS = Tiers(FIRST, "pool", listOf("Restoration", "Revitalisation", "Rejuvenation", "Fancy", "Ornate"),
        listOf( // OSRS's first pool, then each upgrade (stamina potions as super energy, anti-venom as antipoison++)
            listOf(Item(Items.LIMESTONE_BRICK_3420, 5), Item(Items.BUCKET_OF_WATER_1929, 5), Item(Items.SOUL_RUNE_566, 1000), Item(Items.BODY_RUNE_559, 1000)),
            listOf(Item(Items.SUPER_ENERGY4_3016, 10)),
            listOf(Item(Items.PRAYER_POTION4_2434, 10)),
            listOf(Item(Items.MARBLE_BLOCK_8786, 2), Item(Items.SUPER_RESTORE4_3024, 10)),
            listOf(Item(Items.GOLD_LEAF_8784, 5), Item(Items.ANTIPOISON_PLUS_PLUS4_5952, 10), Item(Items.BLOOD_RUNE_565, 1000)),
        ),
        listOf(706, 850, 900, 1950, 3107),
        { BuildHotspot.POOL_SPACE }, { BuildHotspot.POOL_SPACE.decorations.toList() })

    /** The pool will not refresh a player who fought another player this recently (rule Q3). */
    const val PVP_SECONDS = 60

    fun drink(player: Player, pool: Int) {
        if (content.item.PvpRules.foughtWithin(player, PVP_SECONDS)) {
            // no source has the words: ours, noted in open-notes.md
            sendMessage(player, "The pool won't refresh you so soon after fighting another player.")
            return
        }
        val tier = pool - FIRST
        animate(player, 832)
        player.settings.setSpecialEnergy(100)
        if (tier >= 1) player.settings.updateRunEnergy(-100.0)
        if (tier >= 2) player.skills.rechargePrayerPoints()
        if (tier >= 3) for (skill in 0 until Skills.NUM_SKILLS) {
            if (skill == Skills.HITPOINTS || skill == Skills.PRAYER) continue
            if (player.skills.getLevel(skill) < player.skills.getStaticLevel(skill)) player.skills.setLevel(skill, player.skills.getStaticLevel(skill))
        }
        if (tier >= 4) {
            if (player.skills.lifepoints < player.skills.maximumLifepoints) player.skills.lifepoints = player.skills.maximumLifepoints
            curePoison(player)
            removeTimer<Disease>(player)
        }
        sendMessage(player, "You drink from the pool and feel refreshed.")
    }
}

class RejuvenationPoolListener : InteractionListener {
    private val pools = (RejuvenationPool.FIRST..RejuvenationPool.LAST).toList().toIntArray()

    override fun defineListeners() {
        on(pools, IntType.SCENERY, "drink") { player, node ->
            RejuvenationPool.drink(player, node.id)
            return@on true
        }
        on(pools.dropLast(1).toIntArray(), IntType.SCENERY, "upgrade") { player, node ->
            RejuvenationPool.POOLS.openUpgradeMenu(player, node as Scenery)
            return@on true
        }
    }
}

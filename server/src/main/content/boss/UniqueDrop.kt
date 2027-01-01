package content.boss

import content.boss.early.EarlyBosses
import content.boss.kalphiteking.KalphiteKing
import content.boss.zulrah.Zulrah
import content.data.BossKillCounter
import content.system.CollectionLog
import core.api.getAttribute
import core.api.playAudio
import core.api.setAttribute
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.GameWorld

/**
 * OSRS's sound for a boss's unique drop (sotn_muspah_unique_loot_02), a sound effect heard by the one who gets it. OSRS plays it at
 * its newer bosses; with world.early_bosses it plays at every boss here, at the chests of the giants and of Barrows, and for Jad's
 * cape and the phoenix's egglings. The uniques are the items the collection log lists for the bosses, without the ones that come
 * with every kill or are no boss's own ([COMMON]), and the Kalphite King's drygores, which the log lacks.
 */
object UniqueDrop {
    const val SOUND = 6765
    private const val TICK = "academy:unique-drop"

    /** In the log, but nothing rare: the giants' keys, mole skin, phoenix quills, and Zulrah's scales, dragon halberd and spirit seed. */
    val COMMON = setOf(16720, 16722, 7418, 14616, 15700, 3204, 5317)

    val ITEMS: Set<Int> by lazy {
        val tab = CollectionLog.TABS.indexOf("Bosses")
        CollectionLog.CATEGORIES.filter { it.tab == tab }.flatMap { it.items }.toSet() - COMMON + KalphiteKing.DRYGORES.toSet()
    }

    /** Every boss with a drop table: the counted ones, Zulrah, the Kalphite King, and the generals' bodyguards, who share their uniques. */
    val BOSSES: Set<Int> by lazy {
        BossKillCounter.values().flatMap { it.bossId.toList() }.toSet() +
            Zulrah.FORMS.toSet() + setOf(KalphiteKing.MELEE, KalphiteKing.RANGED, KalphiteKing.MAGIC) +
            setOf(6204, 6206, 6208, 6223, 6225, 6227, 6248, 6250, 6252, 6261, 6263, 6265)
    }

    /** [item] of [npc]'s drop goes to [player]. */
    @JvmStatic
    fun dropped(player: Player?, npc: NPC, item: Item) { if (npc.id in BOSSES) got(player, listOf(item)) }

    /** [player] got [items] of a boss: the sound once, however many of them are unique. */
    @JvmStatic
    fun got(player: Player?, items: Collection<Item>) {
        if (player == null || player.isArtificial || !EarlyBosses.on || items.none { it.id in ITEMS }) return
        if (getAttribute(player, TICK, -1) == GameWorld.ticks) return
        setAttribute(player, TICK, GameWorld.ticks)
        playAudio(player, SOUND)
    }
}

package content.interfaces

import core.ServerConstants
import core.api.getVarp
import core.api.sendMessage
import core.api.sendString
import core.api.setVarp
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.ge.PriceIndex
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.net.packet.PacketRepository
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket
import content.skill.slayer.SlayerEquipmentFlags
import org.rs09.consts.Items

/**
 * OSRS's Equipment Stats screen and Items Kept on Death, which the academy client draws over 530's 667 and 102 (the client's
 * AcademyEquipStats) once this world says it handles them ([VARP]); and the bonus list the bank's worn-items panel shares
 * ([BankWorn]). The client adds the text components; their ids are below and the same in the client.
 */
object EquipStats {
    /** Bits of what this world handles; a client draws each OSRS window only then. */
    const val VARP = 3430
    const val STATS_BIT = 1
    const val DEATH_BIT = 2
    const val BANK_BIT = 4
    const val PANE_BIT = 8
    /** With [PANE_BIT]: the window shows a familiar (its strip), not the seed box or the scroll store. */
    const val INFO_BIT = 16

    const val STATS = 667
    const val STATS_LINES = 50 // 667:50..68, [lines] in order
    const val DEATH = 102
    const val RISK = 33 // 102:33, "Items lost are worth"

    @JvmStatic fun handles(player: Player, bit: Int, on: Boolean = true) {
        val v = getVarp(player, VARP)
        setVarp(player, VARP, if (on) v or bit else v and bit.inv())
    }

    /**
     * OSRS's bonus lines, in the client's order: attack stab, slash, crush, magic, range; defence the same and
     * Summoning (530's own); melee strength, ranged strength, magic damage, prayer; undead and slayer; weapon speed's
     * base and actual (a rapid style's tick less), in seconds of this world's tick.
     */
    fun lines(bonuses: IntArray, undead: Double, slayer: Double, speedTicks: Int, rapid: Boolean, tickMs: Long): List<String> {
        fun b(i: Int) = bonuses.getOrElse(i) { 0 }.let { if (it >= 0) "+$it" else "$it" }
        fun pct(x: Double) = "+" + "%.2f".format(java.util.Locale.US, (x - 1) * 100).trimEnd('0').trimEnd('.') + "%"
        fun secs(ticks: Int) = "%.1f".format(java.util.Locale.US, ticks * tickMs / 1000.0) + "s"
        val styles = listOf("Stab", "Slash", "Crush", "Magic", "Range")
        return styles.mapIndexed { i, s -> "$s: ${b(i)}" } +
            styles.mapIndexed { i, s -> "$s: ${b(5 + i)}" } + "Summoning: ${b(10)}" +
            listOf("Melee strength: ${b(11)}", "Ranged strength: ${b(14)}", "Magic damage: ${b(13)}", "Prayer: ${b(12)}",
                "Undead: ${pct(undead)}", "Slayer: ${pct(slayer)}",
                "Base: ${secs(speedTicks)}", "Actual: ${secs(if (rapid) speedTicks - 1 else speedTicks)}")
    }

    /**
     * Every wearable item as the definitions have it now (the academy's own items included): {"items": [{id, slot, twoHanded,
     * speed (a weapon's ticks, else 0), weight, bonuses (the 15 in the engine's order: attack 0-4, defence 5-9, Summoning 10,
     * strength 11, prayer 12, magic damage 13, ranged strength 14)}]}. The client's Item Stats plugin reads it once.
     */
    fun itemStats(): Map<String, Any?> {
        val items = ArrayList<Map<String, Any?>>()
        for ((id, def) in ItemDefinition.getDefinitions().entries.sortedBy { it.key }) {
            val h = def.handlers
            val slot = (h[ItemConfigParser.EQUIP_SLOT] as? Number)?.toInt()
            if (slot == null || !def.isUnnoted) continue
            items.add(linkedMapOf("id" to id, "slot" to slot, "twoHanded" to (h[ItemConfigParser.TWO_HANDED] == true),
                "speed" to (if (slot == EquipmentContainer.SLOT_WEAPON) (h[ItemConfigParser.ATTACK_SPEED] as? Number)?.toInt() ?: 4 else 0),
                "weight" to ((h[ItemConfigParser.WEIGHT] as? Number)?.toDouble() ?: 0.0),
                "bonuses" to ((h[ItemConfigParser.BONUS] as? IntArray)?.toList() ?: emptyList<Int>())))
        }
        return mapOf("items" to items)
    }

    /** The player's lines: what they wear, the salve amulet against undead, the black mask family on task. */
    @JvmStatic fun lines(player: Player): List<String> {
        val neck = player.equipment.get(EquipmentContainer.SLOT_AMULET)?.id
        val undead = when (neck) { Items.SALVE_AMULET_4081 -> 1.15; Items.SALVE_AMULETE_10588 -> 1.2; else -> 1.0 }
        val rapid = player.properties.attackStyle?.style == WeaponInterface.STYLE_RAPID
        return lines(player.properties.bonuses, undead, SlayerEquipmentFlags.getDamAccBonus(player), player.properties.attackSpeed, rapid, ServerConstants.TICK_MS)
    }

    /** 667 opened: the client may draw OSRS's screen; its lines. */
    @JvmStatic fun opened(player: Player) {
        handles(player, STATS_BIT)
        send(player, STATS, STATS_LINES)
    }

    /** The bonuses changed: the lines wherever they are shown. */
    @JvmStatic fun refresh(player: Player) {
        if (player.interfaceManager.hasMainComponent(STATS)) send(player, STATS, STATS_LINES)
        BankWorn.refresh(player)
    }

    fun send(player: Player, iface: Int, first: Int) =
        lines(player).forEachIndexed { i, line -> sendString(player, line, iface, first + i) }

    const val MAX_KEPT = 28 // 102:28, "Max items kept on death"
    const val KEPT = 18 // 102:18, script 118's kept items
    /** The container of the always-kept rewards, which the client moves from 530's lost grid into the kept one. */
    const val ALWAYS = 621 // past the cache's invs (0..546) and BankPresets' 617..620

    /**
     * 102 opened: the client may draw OSRS's look; what the lost items are worth; and, outside a safe zone, the rewards
     * always kept (content.item.KeptOnDeath) under the [kept] that 530's script 118 counted; and those rewards as the
     * container [ALWAYS], whose items the client shows as kept rather than lost.
     */
    @JvmStatic fun keptOnDeath(player: Player, kept: Int) {
        handles(player, DEATH_BIT)
        val containers = DeathTask.getContainers(player)
        val lost = containers[1].toArray().filterNotNull()
        val worth = riskValue(lost) { id -> if (id == Items.COINS_995) 1 else PriceIndex.getValue(id) }
        sendString(player, "Items lost are worth:<br><col=ffffff>${"%,d".format(worth)}</col> coins", DEATH, RISK)
        val always = containers[2].itemCount()
        val rewards = containers[2].toArray().filterNotNull().toTypedArray<Item?>()
        PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, -1, -2, ALWAYS, rewards, rewards.size, false))
        val settings = core.api.IfaceSettingsBuilder().enableAllOptions().build()
        player.packetDispatch.sendIfaceSettings(settings, KEPT, DEATH, 0, containers[0].itemCount() + always) // their Item option too
        if (always > 0 && player.zoneMonitor.type == 0) sendString(player, maxKept(kept, always), DEATH, MAX_KEPT)
    }

    /** Script 118's "Max items kept on death" with the always-kept rewards on its last line. */
    fun maxKept(kept: Int, always: Int) =
        "<col=ffcc33>Max items kept on death :<br><col=ffcc33>~ $kept ~<br><col=ffcc33>+ $always always kept"

    /** What [items] are worth at [price] each (a note at its item's price), as OSRS's guide-price risk. */
    fun riskValue(items: List<Item>, price: (Int) -> Int): Long = items.sumOf { item ->
        val def = ItemDefinition.forId(item.id)
        val id = if (def.isUnnoted) item.id else def.noteId
        price(id).toLong() * item.amount
    }

    /** The worn equipment tab's Call follower (387:[CALL_FOLLOWER], which the academy client adds), as 530's summoning orb's (662:51). */
    const val CALL_FOLLOWER = 66

    /** Calls the familiar or pet to the player's side; false (and 530's line) with none out. */
    @JvmStatic fun callFollower(player: Player): Boolean {
        if (!player.familiarManager.hasFamiliar()) {
            sendMessage(player, "You don't have a follower.")
            return false
        }
        player.familiarManager.familiar.call()
        return true
    }
}

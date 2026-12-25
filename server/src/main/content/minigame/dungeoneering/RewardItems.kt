package content.minigame.dungeoneering

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.repository.Repository
import core.tools.END_DIALOGUE
import org.rs09.consts.Items

/**
 * The Rewards trader's goods (the 2010-2011 wiki's Dungeoneering/Rewards): their ids (601's id + 1400; 634's at
 * 20301-20315, server/tools/cache Rs601.kt DG_REWARD_634), the chaotics', Gravite's and the reward shields' charge and
 * the trader's Recharge. Their stats are item_configs.json's; their effects are [RewardEffects], [RewardRunes],
 * [RewardScrolls] and [Herbicide].
 *
 * Charge is the item's own (Item.charge): [FULL] (1,000, an Item's default) is 100%, one charge a tenth of a percent,
 * and a worn piece loses one each [TICKS_PER_CHARGE] ticks its wearer is in combat, so a full one lasts 10 hours of
 * combat. The shop sells one at 20% ([bought]). At none left it breaks into the pack as its broken copy (the next id),
 * which will not be wielded until the trader mends it: 20,000 coins, or 2,000 coins and 200 tokens, for each 1% it
 * lacks (Gravite half the coins, and 65 tokens: "1000gp and 65 tokens per 1%", the Gravite pages of 2011), so 2,000,000 coins or 200,000 coins and 20,000 tokens from nothing.
 */
object RewardItems {
    const val LONGBOW_SIGHT = 19730
    const val MAPLE_LONGBOW_SIGHTED = 19731
    const val MAGIC_LONGBOW_SIGHTED = 19732
    const val ARCANE_PULSE_NECKLACE = 19733
    const val ARCANE_BLAST_NECKLACE = 19734
    const val ARCANE_STREAM_NECKLACE = 19735
    const val SCROLL_OF_LIFE = 19736
    const val ANTI_POISON_TOTEM = 19740
    const val NATURE_STAFF = 19741
    const val LAW_STAFF = 19742
    const val SCROLL_OF_RENEWAL = 19743
    const val SCROLL_OF_AUGURY = 19744
    const val TOME_OF_FROST = 19746
    const val MERCENARYS_GLOVES = 19747
    const val CHAOTIC_RAPIER = 19749
    const val CHAOTIC_LONGSWORD = 19751
    const val CHAOTIC_MAUL = 19753
    const val CHAOTIC_STAFF = 19755
    const val CHAOTIC_CROSSBOW = 19757
    const val CHAOTIC_KITESHIELD = 19759
    const val EAGLE_EYE_KITESHIELD = 19761
    const val FARSEER_KITESHIELD = 19763
    const val GRAVITE_RAPIER = 19765
    const val GRAVITE_LONGSWORD = 19767
    const val GRAVITE_2H = 19769
    const val GRAVITE_STAFF = 19771
    const val GRAVITE_SHORTBOW = 19773
    const val RING_OF_VIGOUR = 20301
    const val SCROLL_OF_EFFICIENCY = 20302
    const val MAGICAL_BLASTBOX = 20303
    const val HERBICIDE = 20304
    const val TWISTED_BIRD_SKULL_NECKLACE = 20305
    const val SPLIT_DRAGONTOOTH_NECKLACE = 20306
    const val DEMON_HORN_NECKLACE = 20307
    const val CELESTIAL_SURGEBOX = 20308
    const val SCROLL_OF_CLEANSING = 20309
    const val AMULET_OF_ZEALOTS = 20310
    const val SPIRIT_CAPE = 20311
    const val SCROLL_OF_RIGOUR = 20312

    val CHAOTIC = intArrayOf(CHAOTIC_RAPIER, CHAOTIC_LONGSWORD, CHAOTIC_MAUL, CHAOTIC_STAFF, CHAOTIC_CROSSBOW, CHAOTIC_KITESHIELD, EAGLE_EYE_KITESHIELD, FARSEER_KITESHIELD)
    val GRAVITE = intArrayOf(GRAVITE_RAPIER, GRAVITE_LONGSWORD, GRAVITE_2H, GRAVITE_STAFF, GRAVITE_SHORTBOW)
    val DEGRADING = CHAOTIC + GRAVITE
    val BROKEN = DEGRADING.map { it + 1 }.toIntArray()
    fun broken(id: Int) = id + 1
    fun whole(id: Int) = if (id in BROKEN) id - 1 else id

    const val FULL = 1000
    const val TICKS_PER_CHARGE = 60
    private const val COMBAT_TICKS = "dg:combat-ticks"

    /** What the shop hands over for [id]: a piece that wears out at 20% charge, anything else as it is. */
    fun bought(id: Int): Item = if (id in DEGRADING) Item(id, 1, FULL / 5) else Item(id)

    /** Whole percents of charge left (a broken piece has none). */
    fun percent(item: Item) = if (item.id in BROKEN) 0 else item.charge.coerceAtMost(FULL) / 10

    /** A tick of [player]'s: in combat, each [TICKS_PER_CHARGE]th takes a charge from the worn weapon and shield that wear out. */
    fun combatTick(player: Player) {
        if (!player.inCombat()) return
        val n = player.getAttribute(COMBAT_TICKS, 0) + 1
        player.setAttribute(COMBAT_TICKS, n)
        if (n % TICKS_PER_CHARGE != 0) return
        for (slot in intArrayOf(EquipmentSlot.WEAPON.ordinal, EquipmentSlot.SHIELD.ordinal)) {
            val item = player.equipment[slot] ?: continue
            if (item.id !in DEGRADING) continue
            item.charge = item.charge.coerceAtMost(FULL) - 1
            if (item.charge > 0) continue
            player.equipment.remove(item)
            addItemOrDrop(player, broken(item.id))
            sendMessage(player, "Your ${item.name.lowercase()} has run out of charge and broken.")
        }
    }

    /** Coins, then tokens, to mend [item] to full: [missing] percents at 20,000 coins, or 2,000 coins and 200 tokens, each (Gravite 10,000, or 1,000 and 65). */
    fun cost(item: Item, tokens: Boolean, player: Player? = null): Pair<Int, Int> {
        val m = missing(item)
        val half = if (whole(item.id) in GRAVITE) 2 else 1
        val (coins, toks) = if (tokens) Pair(2_000 * m / half, if (half == 2) 65 * m else 200 * m) else Pair(20_000 * m / half, 0)
        return Pair(DaemonheimTasks.recharge(player, coins), DaemonheimTasks.recharge(player, toks)) // the Hard tasks' aura: 5% less
    }

    fun missing(item: Item) = 100 - percent(item)

    /** The trader mends [item] (in [player]'s pack) to full for [cost]; false, with his word why, when it can't be paid. */
    fun repair(player: Player, item: Item, tokens: Boolean): Boolean {
        if (missing(item) <= 0) return false
        val (coins, toks) = cost(item, tokens, player)
        if (!inInventory(player, Items.COINS_995, coins)) {
            sendMessage(player, "You need ${"%,d".format(coins)} coins for that.")
            return false
        }
        if (toks > Dungeoneering.tokens(player)) {
            sendMessage(player, "You need ${"%,d".format(toks)} Dungeoneering tokens for that.")
            return false
        }
        if (toks > 0 && !Dungeoneering.spendTokens(player, toks)) return false
        if (!removeItem(player, Item(Items.COINS_995, coins))) return false
        player.inventory.replace(Item(whole(item.id), 1, FULL), item.slot)
        return true
    }

    /** The first piece in [player]'s pack the trader can mend. */
    fun needsRepair(player: Player): Item? =
        player.inventory.toArray().firstOrNull { it != null && (it.id in BROKEN || (it.id in DEGRADING && missing(it) > 0)) }

    /** Rewards trader, Recharge. */
    fun recharge(player: Player, npc: NPC) {
        if (needsRepair(player) == null) sendNPCDialogue(player, KinshipListeners.TRADER, "You have nothing I can mend.", FacialExpression.WORRIED)
        else openDialogue(player, RechargeDialogue(), npc)
    }

    /** The longbow sight on a maple or magic longbow: its sighted bow (+110 or +140 ranged attack, a tick faster). */
    fun sight(player: Player, sight: Item, bow: Item) {
        if (!removeItem(player, sight) || !removeItem(player, bow)) return
        addItem(player, if (bow.id == Items.MAPLE_LONGBOW_851) MAPLE_LONGBOW_SIGHTED else MAGIC_LONGBOW_SIGHTED)
        sendMessage(player, "You attach the sight to the longbow.")
    }

    /** Wielded and broken pieces refused; check-charges; the longbow sight on its bows. */
    class Listeners : InteractionListener {
        override fun defineListeners() {
            onEquip(BROKEN) { player, node ->
                sendMessage(player, "Your ${node.name.lowercase()} needs recharging by the Rewards trader in Daemonheim.")
                false
            }
            on(DEGRADING, IntType.ITEM, "check-charges") { player, node ->
                sendMessage(player, "Your ${node.name.lowercase()} has ${percent(node.asItem())}% of its charge left.")
                true
            }
            onUseWith(IntType.ITEM, LONGBOW_SIGHT, Items.MAPLE_LONGBOW_851, Items.MAGIC_LONGBOW_859) { player, used, with -> sight(player, used.asItem(), with.asItem()); true }
            on(intArrayOf(MAPLE_LONGBOW_SIGHTED, MAGIC_LONGBOW_SIGHTED), IntType.ITEM, "dismantle") { player, node ->
                if (freeSlots(player) < 1) { sendMessage(player, "You need a free space in your pack for the sight."); return@on true }
                if (removeItem(player, node.asItem())) {
                    addItem(player, if (node.id == MAPLE_LONGBOW_SIGHTED) Items.MAPLE_LONGBOW_851 else Items.MAGIC_LONGBOW_859)
                    addItem(player, LONGBOW_SIGHT)
                    sendMessage(player, "You take the sight off the longbow.")
                }
                true
            }
        }
    }

    class Ticks : TickListener {
        override fun tick() { for (p in Repository.players) if (p != null && p.isActive) combatTick(p) }
    }
}

/** The Rewards trader's Recharge: the first worn-down piece in the pack, for coins or for coins and tokens. */
class RechargeDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        val item = RewardItems.needsRepair(p) ?: run { end(); stage = END_DIALOGUE; return }
        val (coins, _) = RewardItems.cost(item, false, p)
        val (some, tokens) = RewardItems.cost(item, true, p)
        when (stage) {
            0 -> { npcl(FacialExpression.WORRIED, "Your ${item.name.lowercase()} has ${RewardItems.percent(item)}% of its charge. I can mend it for ${"%,d".format(coins)} coins, or for ${"%,d".format(some)} coins and ${"%,d".format(tokens)} tokens."); stage = 1 }
            1 -> { options("${"%,d".format(coins)} coins.", "${"%,d".format(some)} coins and ${"%,d".format(tokens)} tokens.", "Not now."); stage = 2 }
            2 -> {
                end(); stage = END_DIALOGUE
                if (buttonID in 1..2 && RewardItems.repair(p, item, buttonID == 2)) sendNPCDialogue(p, KinshipListeners.TRADER, "There. Good as new.", FacialExpression.NEUTRAL)
            }
        }
    }
}

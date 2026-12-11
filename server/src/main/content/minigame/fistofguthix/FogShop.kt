package content.minigame.fistofguthix

import content.item.EquipmentDegrader
import content.minigame.fistofguthix.FistOfGuthix as Fog
import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.entity.skill.Skills
import core.tools.END_DIALOGUE
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Reggie's reward shop (interface 732, whose rows print the 2009 costs and recharge prices this table copies), his
 * recharging and uncharging, and the wear of the rewards: the robes, coifs and shields lose a fifth of their charge
 * every [WEAR_TICKS] ticks of combat, as Barrows armour does, down to the tradable 0 form; gauntlets keep their charge
 * until Reggie takes it; the gloves' work and wear are the inherited FOGGlovesManager's.
 */
object FogShop {
    class Reward(val id: Int, val cost: Int, val recharge: Int = 0)

    /** button on 732 -> reward, in the interface's order */
    val REWARDS = linkedMapOf(
        2 to Reward(Items.DRUIDIC_MAGE_TOP_100_12894, 300, 100), 7 to Reward(Items.DRUIDIC_MAGE_BOTTOM_100_12901, 200, 70), 12 to Reward(Items.DRUIDIC_MAGE_HOOD_100_12887, 100, 35),
        19 to Reward(Items.COMBAT_ROBE_TOP_100_12971, 150, 50), 24 to Reward(Items.COMBAT_ROBE_BOTTOM_100_12978, 100, 35), 29 to Reward(Items.COMBAT_HOOD_100_12964, 50, 15),
        36 to Reward(Items.BATTLE_ROBE_TOP_100_12873, 1500, 500), 41 to Reward(Items.BATTLE_ROBE_BOTTOM_100_12880, 1000, 350), 46 to Reward(Items.BATTLE_HOOD_100_12866, 250, 80),
        53 to Reward(Items.GREEN_DHIDE_COIF_100_12936, 150, 25), 58 to Reward(Items.BLUE_DHIDE_COIF_100_12943, 200, 35), 63 to Reward(Items.RED_DHIDE_COIF_100_12950, 300, 50), 68 to Reward(Items.BLACK_DHIDE_COIF_100_12957, 500, 75),
        75 to Reward(Items.BRONZE_GAUNTLETS_12985, 15, 3), 80 to Reward(Items.IRON_GAUNTLETS_12988, 30, 5), 85 to Reward(Items.STEEL_GAUNTLETS_12991, 50, 8), 90 to Reward(Items.BLACK_GAUNTLETS_12994, 75, 13),
        95 to Reward(Items.MITHRIL_GAUNTLETS_12997, 100, 17), 100 to Reward(Items.ADAMANT_GAUNTLETS_13000, 150, 25), 105 to Reward(Items.RUNE_GAUNTLETS_13003, 200, 35), 110 to Reward(Items.DRAGON_GAUNTLETS_13006, 300, 50),
        117 to Reward(Items.ADAMANT_SPIKESHIELD_100_12908, 50, 8), 122 to Reward(Items.ADAMANT_BERSERKER_SHIELD_100_12915, 100, 17), 127 to Reward(Items.RUNE_SPIKESHIELD_100_12922, 200, 35), 132 to Reward(Items.RUNE_BERSERKER_SHIELD_100_12929, 300, 50),
        139 to Reward(Items.IRIT_GLOVES_12856, 75), 144 to Reward(Items.AVANTOE_GLOVES_12857, 100), 149 to Reward(Items.KWUARM_GLOVES_12858, 200), 154 to Reward(Items.CADANTINE_GLOVES_12859, 200),
        161 to Reward(Items.SWORDFISH_GLOVES_12860, 200), 166 to Reward(Items.SHARK_GLOVES_12861, 200), 171 to Reward(Items.DRAGON_SLAYER_GLOVES_12862, 200),
        176 to Reward(Items.AIR_RUNECRAFTING_GLOVES_12863, 75), 181 to Reward(Items.WATER_RUNECRAFTING_GLOVES_12864, 75), 186 to Reward(Items.EARTH_RUNECRAFTING_GLOVES_12865, 75),
    )

    /** the robes, coifs and shields: seventeen families of 100/80/60/40/20/0 forms, seven ids apart from the battle hood on */
    val WEARING = (0 until 17).map { k -> (0..5).map { 12866 + 7 * k + it } }
    /** gauntlets: charged id -> worn-out id */
    val GAUNTLETS = (0 until 8).associate { (12985 + 3 * it) to (12986 + 3 * it) }
    /** about six hours of combat to wear a piece from 100 to 0 (the rune berserker shield article), in five steps */
    const val WEAR_TICKS = 7200

    fun family(id: Int) = WEARING.firstOrNull { id in it }
    fun rewardFor(full: Int) = REWARDS.values.first { it.id == full }

    /** Buys [amount] of the reward on [button] for tokens. Returns how many were bought. */
    fun buy(player: Player, button: Int, amount: Int): Int {
        val reward = REWARDS[button] ?: return 0
        val name = ItemDefinition.forId(reward.id).name.replace(" 100", "")
        val have = amountInInventory(player, Fog.TOKEN)
        val n = minOf(amount, have / reward.cost, freeSlots(player))
        if (have < reward.cost) { sendMessage(player, "You need ${reward.cost} tokens to buy the $name."); return 0 }
        if (n <= 0) { sendMessage(player, "You don't have enough inventory space."); return 0 }
        removeItem(player, Item(Fog.TOKEN, reward.cost * n))
        addItem(player, reward.id, n)
        content.system.CollectionLog.obtain(player, reward.id, n) // the collection log's Fist of Guthix
        sendMessage(player, "You buy ${if (n == 1) "the" else "$n"} $name for ${reward.cost * n} tokens.")
        return n
    }

    /** Reggie's work on an item used on him: recharge a worn piece or gauntlets for tokens, or take the charge out for free. */
    fun service(player: Player, item: Item): Boolean {
        val fam = family(item.id)
        val worn = GAUNTLETS.entries.firstOrNull { it.value == item.id }
        when {
            fam != null && item.id != fam[0] -> {
                val price = rewardFor(fam[0]).recharge
                if (!removeItem(player, Item(Fog.TOKEN, price))) { sendNPCDialogue(player, Fog.REGGIE, "Recharging that costs $price tokens."); return true }
                replace(player, item, fam[0])
                sendNPCDialogue(player, Fog.REGGIE, "There you go, good as new. That's $price tokens.")
            }
            worn != null -> {
                val price = rewardFor(worn.key).recharge
                if (!removeItem(player, Item(Fog.TOKEN, price))) { sendNPCDialogue(player, Fog.REGGIE, "Recharging those costs $price tokens."); return true }
                replace(player, item, worn.key)
                sendNPCDialogue(player, Fog.REGGIE, "There you go, good as new. That's $price tokens.")
            }
            fam != null || item.id in GAUNTLETS -> openDialogue(player, UnchargeDialogue(item))
            else -> sendNPCDialogue(player, Fog.REGGIE, "I only deal in Fist of Guthix rewards.")
        }
        return true
    }

    fun uncharge(player: Player, item: Item) {
        val to = family(item.id)?.get(5) ?: GAUNTLETS[item.id] ?: return
        replace(player, item, to)
        sendNPCDialogue(player, Fog.REGGIE, "Done. It has no charge left, so you can trade it now.")
    }

    private fun replace(player: Player, item: Item, to: Int) {
        val slot = player.inventory.getSlot(item)
        if (slot >= 0) player.inventory.replace(Item(to), slot)
    }

    /** Asks before Reggie drains a charged piece. */
    class UnchargeDialogue(private val item: Item) : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                0 -> { npcl(FacialExpression.NEUTRAL, "Want me to take all the charge out of that? It'll be tradable, but you'll pay to have it recharged."); stage = 1 }
                1 -> { options("Yes, uncharge it.", "No, thanks."); stage = 2 }
                2 -> { end(); stage = END_DIALOGUE; if (buttonID == 1) uncharge(player!!, item) }
            }
        }
    }

    // ---- academy: token sinks for accounts that have outgrown the 2009 shop ----------------------------------------------

    /** The skills the druids train, in the order Reggie lists them. */
    val TRAINED = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.HITPOINTS, Skills.RANGE, Skills.MAGIC, Skills.PRAYER)
    const val TRAIN_MIN_LEVEL = 25

    /**
     * academy: experience a token buys in [skill]: half of Pest Control's per point (floor(level^2 / 600) x 35 for the melee
     * skills and hitpoints, 32 for ranged and magic, 18 for prayer), so a level-99 skill takes 280 Attack experience a
     * token, and a big win (25 tokens) about 7,000.
     */
    fun xpPerToken(player: Player, skill: Int): Int {
        val lv = getStatLevel(player, skill)
        val n = when (skill) { Skills.PRAYER -> 18; Skills.RANGE, Skills.MAGIC -> 32; else -> 35 }
        return lv * lv / 600 * n / 2
    }

    /** Experience for [tokens] tokens in [skill]: a tenth more for a hundred at once, as Pest Control pays. */
    fun xpFor(player: Player, skill: Int, tokens: Int) = (xpPerToken(player, skill) * tokens * (if (tokens >= 100) 1.1 else 1.0)).toInt()

    /** Spends [tokens] tokens on [skill] experience. True if paid. */
    fun train(player: Player, skill: Int, tokens: Int): Boolean {
        val name = Skills.SKILL_NAME[skill]
        if (getStatLevel(player, skill) < TRAIN_MIN_LEVEL) { sendNPCDialogue(player, Fog.REGGIE, "The druids only train those with $TRAIN_MIN_LEVEL $name or more."); return false }
        val xp = xpFor(player, skill, tokens)
        if (!removeItem(player, Item(Fog.TOKEN, tokens))) { sendNPCDialogue(player, Fog.REGGIE, "That takes $tokens tokens, and you don't have them."); return false }
        player.skills.addExperienceAsListed(skill, xp.toDouble()) // bought XP, as listed (x1; the tokens already come at the preset's rate)
        sendNPCDialogue(player, Fog.REGGIE, "The druids have trained you: $xp $name experience for $tokens tokens.")
        return true
    }

    /** academy: things a member uses every day, for tokens: a ring of duelling (it teleports here) and the druids' Guthix rest tea. */
    class Good(val id: Int, val cost: Int, val name: String)
    val GOODS = listOf(Good(Items.RING_OF_DUELLING8_2552, 8, "ring of duelling"), Good(Items.GUTHIX_REST4_4417, 3, "Guthix rest"))

    /**
     * academy: the reward worth playing for. OSRS's prayer scrolls, read once to unlock Rigor or Augury for the
     * account (content.skill.prayer.ScrollPrayers); untradeable. A win pays 2 to 25 tokens (about 12 for a good one) and a loss
     * 1 or 2, so at some eight tokens a game a scroll is about fifty games: a few evenings each.
     */
    const val SCROLL_COST = 400
    val SCROLLS = listOf(Good(content.skill.prayer.ScrollPrayers.DEXTEROUS_SCROLL, SCROLL_COST, "dexterous prayer scroll"), Good(content.skill.prayer.ScrollPrayers.ARCANE_SCROLL, SCROLL_COST, "arcane prayer scroll"))

    fun buyGood(player: Player, good: Good): Boolean {
        if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough inventory space."); return false }
        if (!removeItem(player, Item(Fog.TOKEN, good.cost))) { sendNPCDialogue(player, Fog.REGGIE, "A ${good.name} costs ${good.cost} tokens."); return false }
        addItem(player, good.id)
        sendMessage(player, "You buy a ${good.name} for ${good.cost} tokens.")
        return true
    }

    /** academy: charged gauntlets lose their charge when their owner dies in them, or carrying them, outside a safe game (2009). */
    @JvmStatic
    fun wearOutGauntlets(player: Player) {
        for (c in listOf(player.inventory, player.equipment)) for ((slot, item) in c.toArray().withIndex()) {
            val worn = GAUNTLETS[item?.id ?: continue] ?: continue
            c.replace(Item(worn), slot)
        }
    }

    /**
     * Reggie: the shop, the druids' training and goods, and recharging. Pages stay within three lines so none runs into
     * "Click here to continue".
     */
    class ReggieDialogue : DialogueFile() {
        private var skill = Skills.ATTACK
        private val packs = intArrayOf(10, 50, 100)

        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            when (stage) {
                0 -> { npcl(FacialExpression.FRIENDLY, "Hello there. Spend your tokens with me, or hand me a reward you want recharged."); stage = 1 }
                1 -> { options("Let's see what you have.", "What else can my tokens buy?", "How does recharging work?", "Goodbye."); stage = 2 }
                2 -> when (buttonID) {
                    1 -> { end(); openInterface(p, Fog.SHOP) }
                    2 -> { playerl("What else can my tokens buy?"); stage = 30 }
                    3 -> { playerl("How does recharging work?"); stage = 10 }
                    else -> { playerl("Goodbye."); stage = END_DIALOGUE }
                }
                10 -> { npcl(FacialExpression.FRIENDLY, "Robes, coifs and shields wear down as you fight in them. Use one on me and I'll recharge it for the price on my list."); stage = 11 }
                11 -> { npcl(FacialExpression.FRIENDLY, "Gauntlets keep their charge until you die wearing or carrying them, outside a safe game. Gloves crumble once used up."); stage = 12 }
                12 -> { npcl(FacialExpression.FRIENDLY, "And I'll take the charge out of anything for free, so you can trade it."); stage = 1 }
                30 -> { npcl(FacialExpression.FRIENDLY, "The druids will train you in combat for tokens. I also keep a few things the regulars like."); stage = 31 }
                31 -> { options("Training with the druids", "A ring of duelling (${GOODS[0].cost} tokens)", "A Guthix rest (${GOODS[1].cost} tokens)", "Prayer scrolls: Rigor and Augury", "Never mind."); stage = 32 }
                32 -> when (buttonID) {
                    1 -> skillsPage1()
                    2 -> { end(); buyGood(p, GOODS[0]) }
                    3 -> { end(); buyGood(p, GOODS[1]) }
                    4 -> { npcl(FacialExpression.FRIENDLY, "The druids' scrolls each teach a prayer for good: Rigor for archers, Augury for mages. 74 and 77 Prayer, and 70 Defence."); stage = 60 }
                    else -> { options("Let's see what you have.", "What else can my tokens buy?", "How does recharging work?", "Goodbye."); stage = 2 }
                }
                40 -> when (buttonID) {
                    in 1..4 -> amounts(TRAINED[buttonID - 1])
                    else -> { options("Ranged", "Magic", "Prayer", "Back"); stage = 41 }
                }
                41 -> when (buttonID) {
                    in 1..3 -> amounts(TRAINED[buttonID + 3])
                    else -> skillsPage1()
                }
                50 -> { end(); if (buttonID in 1..3) train(p, skill, packs[buttonID - 1]) }
                60 -> { options("Dexterous prayer scroll: Rigor ($SCROLL_COST tokens)", "Arcane prayer scroll: Augury ($SCROLL_COST tokens)", "Never mind."); stage = 61 }
                61 -> { end(); if (buttonID in 1..2) buyGood(p, SCROLLS[buttonID - 1]) }
            }
        }

        private fun skillsPage1() { options("Attack", "Strength", "Defence", "Hitpoints", "More..."); stage = 40 }

        private fun amounts(s: Int) {
            skill = s
            val p = player!!
            if (getStatLevel(p, s) < TRAIN_MIN_LEVEL) { npcl(FacialExpression.FRIENDLY, "The druids only train those with $TRAIN_MIN_LEVEL ${Skills.SKILL_NAME[s]} or more."); stage = 1; return }
            options(*packs.map { "$it tokens: ${xpFor(p, s, it)} xp" }.toTypedArray(), "Never mind."); stage = 50
        }
    }
}

/**
 * The robes' set effects (2009): a charged druidic mage set makes binding spells land more often (about 4.5% more:
 * 76% to 80.5%); a charged combat robe set gives a combat spell a 1 in 20 chance of using no catalytic runes, and a
 * charged battle robe set a 1 in 8 chance that the robes supply its mind, chaos, death or blood runes.
 */
object FogRobes {
    private val BATTLE = intArrayOf(0, 1, 2); private val DRUIDIC = intArrayOf(3, 4, 5); private val COMBAT = intArrayOf(14, 15, 16)
    private val MAGIC_RUNES = setOf(Items.MIND_RUNE_558, Items.CHAOS_RUNE_562, Items.DEATH_RUNE_560, Items.BLOOD_RUNE_565, Items.CATALYTIC_RUNE_12851)
    private val CATALYTIC = MAGIC_RUNES + setOf(Items.BODY_RUNE_559, Items.NATURE_RUNE_561, Items.LAW_RUNE_563, Items.COSMIC_RUNE_564, Items.SOUL_RUNE_566, Items.ASTRAL_RUNE_9075)

    /** Every piece of the set worn, and charged (not the 0 form). */
    fun wears(p: Player, set: IntArray) = set.all { k -> FogShop.WEARING[k].take(5).any { p.equipment.containsItem(Item(it)) } }

    /** academy hook (MagicSpell): takes out of [runes], the runes a combat spell is about to use, whatever the robes supply. */
    @JvmStatic
    fun spare(p: Player, runes: MutableList<Item>) {
        val supplied = when {
            wears(p, BATTLE) && RandomFunction.random(8) == 0 -> MAGIC_RUNES
            wears(p, COMBAT) && RandomFunction.random(20) == 0 -> CATALYTIC
            else -> return
        }
        if (runes.removeIf { it.id in supplied }) sendMessage(p, "Your spell draws some of its destructive power from your robes.")
    }

    /** academy hook (MagicSwingHandler): a binding spell that missed lands anyway, for a druidic set, about a fifth of the time. */
    @JvmStatic
    fun binds(caster: core.game.node.entity.Entity, spell: core.game.node.entity.combat.spell.CombatSpell?): Boolean =
        caster is Player && spell is content.skill.magic.BindSpell && wears(caster, DRUIDIC) && RandomFunction.random(100) < 19
}

class FogShopListeners : InteractionListener, InterfaceListener {
    override fun defineListeners() {
        for (fam in FogShop.WEARING) EquipmentDegrader.registerSet(FogShop.WEAR_TICKS, fam.toTypedArray())
        on(Fog.REGGIE, IntType.NPC, "talk-to") { player, node -> openDialogue(player, FogShop.ReggieDialogue(), node as NPC); true }
        on(Fog.REGGIE, IntType.NPC, "trade") { player, _ -> openInterface(player, Fog.SHOP); true }
        val serviced = (FogShop.WEARING.flatten() + FogShop.GAUNTLETS.keys + FogShop.GAUNTLETS.values).toIntArray()
        onUseWith(IntType.NPC, serviced, Fog.REGGIE) { player, used, _ -> FogShop.service(player, used.asItem()) }
    }

    override fun defineInterfaceListeners() {
        on(Fog.SHOP) { player, _, opcode, button, _, _ ->
            val reward = FogShop.REWARDS[button] ?: return@on true
            val name = ItemDefinition.forId(reward.id).name.replace(" 100", "")
            when (opcode) {
                155 -> sendMessage(player, "$name: costs ${reward.cost} tokens${if (reward.recharge > 0) ", ${reward.recharge} to recharge" else ""}.")
                196 -> FogShop.buy(player, button, 1)
                124 -> FogShop.buy(player, button, 5)
                199 -> FogShop.buy(player, button, 10)
                234 -> sendMessage(player, ItemDefinition.forId(reward.id).examine)
            }
            true
        }
    }
}

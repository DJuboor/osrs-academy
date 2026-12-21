package content.bots

import content.skill.smithing.Bars
import content.skill.smithing.SmithingPulse
import core.game.bots.Script
import core.game.bots.SkillingBotAssembler
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.tools.RandomFunction
import org.rs09.consts.Items

class VarrockSmither : Script() {
    private val recipe = Bars.STEEL_ARROW_TIPS
    private val bar = Items.STEEL_BAR_2353
    private val bank = Location(3185, 3436, 0)
    private val forge = Location(3186, 3425, 0)

    init {
        skills[Skills.SMITHING] = RandomFunction.random(35, 99)
        inventory.add(Item(Items.HAMMER_2347))
    }

    override fun init(isPlayer: Boolean) {
        super.init(isPlayer)
        if (!isPlayer) bot.bank.add(Item(bar, 26000))
    }

    override fun tick() {
        if (enRoute()) return
        val remaining = bot.inventory.getAmount(bar)
        if (remaining > 0) {
            if (bot.atWorkshop(forge, 3) { it.name.equals("Anvil", true) } != null)
                bot.pulseManager.run(SmithingPulse(bot, Item(recipe.product), recipe, remaining))
            return
        }
        if (bot.atWorkshop(bank, 4) { it.name.equals("Bank booth", true) } == null) return
        bot.bankOutput(recipe.product)
        if (bot.inventory.getAmount(recipe.product) == 0)
            bot.bank.takeItem(bot.bank.getSlot(Item(bar)), bot.inventory.freeSlots() - 1)
    }

    override fun newInstance() = VarrockSmither().also {
        it.bot = SkillingBotAssembler().produce(SkillingBotAssembler.Wealth.RICH, Location(3189, 3436, 0))
    }
}

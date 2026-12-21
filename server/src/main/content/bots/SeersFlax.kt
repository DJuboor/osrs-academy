package content.bots

import content.skill.crafting.SpinningItem
import content.skill.crafting.SpinningPulse
import core.game.bots.*
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Items

@PlayerCompatible
@ScriptName("Seers' Village Flax Spinning")
@ScriptDescription("Pick flax and spin it into string. Start in the flax field near Seers' Village.")
@ScriptIdentifier("seers_flax")
class SeersFlax : Script() {
    private val field = Location(2738, 3444, 0)
    private val wheel = Location(2711, 3471, 1)
    private val bank = Location(2724, 3491, 0)
    private var spinning = false

    init {
        skills[Skills.CRAFTING] = 10
    }

    override fun tick() {
        if (enRoute()) return
        // A resident saved at the exchange by the older selling route is outside local walking range.
        // Never transport a player running the compatible script.
        if (bot.isArtificial && bot.location.withinMaxnormDistance(Location(3165, 3487, 0), 24)) {
            scriptAPI.teleport(Location(2756, 3478, 0))
            return
        }
        val flax = bot.inventory.getAmount(Items.FLAX_1779)
        val strings = bot.inventory.getAmount(Items.BOW_STRING_1777)
        if (flax == 0) spinning = false
        else if (bot.inventory.freeSlots() == 0 || bot.location.z == 1) spinning = true
        when {
            spinning -> if (bot.atWorkshop(wheel, 3) { it.id == 25824 } != null)
                bot.pulseManager.run(SpinningPulse(bot, Item(Items.FLAX_1779), flax, SpinningItem.FLAX))
            strings > 0 -> if (bot.atWorkshop(bank, 4) { it.id == 25808 } != null)
                bot.bankOutput(Items.BOW_STRING_1777)
            bot.inventory.freeSlots() > 0 -> bot.atWorkshop(field, 6) { it.id == 2646 && it.isActive }?.let { plant ->
                scriptAPI.interact(bot, plant, "Pick")
            }
        }
    }

    override fun newInstance() = SeersFlax().also {
        it.bot = SkillingBotAssembler().produce(SkillingBotAssembler.Wealth.POOR, bot.startLocation)
    }
}

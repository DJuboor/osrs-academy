package content.skill.farming

import core.api.*
import core.cache.def.impl.SceneryDefinition
import core.game.interaction.OptionHandler
import core.game.node.Node
import content.skill.summoning.GiantEntNPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.update.flag.context.Animation
import core.plugin.Initializable
import core.plugin.Plugin
import org.rs09.consts.Items
import org.rs09.consts.Sounds

val livesBased = arrayOf(PatchType.HERB_PATCH, PatchType.CACTUS_PATCH, PatchType.HOPS_PATCH, PatchType.ALLOTMENT)

@Initializable
class CropHarvester : OptionHandler() {

    override fun newInstance(arg: Any?): Plugin<Any> {
        SceneryDefinition.setOptionHandler("harvest", this)
        SceneryDefinition.setOptionHandler("pick", this)
        return this
    }

    companion object {
        @JvmStatic
        fun harvestPulse(player: Player?, node: Node?, crop: Int): Pulse? {
            player ?: return null
            node ?: return null
            val fPatch = FarmingPatch.forObject(node.asScenery())
            fPatch ?: return null
            val patch = fPatch.getPatchFor(player)
            val patchName = patch.patch.type.displayName()
            val plantable = patch.plantable
            plantable ?: return null
            var firstHarvest = true

            return object : Pulse(0) {
                override fun pulse(): Boolean {
                    var reward = Item(crop)

                    if (!hasSpaceFor(player, reward) && content.skill.slayer.HerbSack.harvestRoom(player, crop) < 1) { // academy: or a gatherer's sack's
                        sendMessage(player, "You have run out of inventory space.")
                        return true
                    }

                    val familiar = player.familiarManager.familiar
                    if (familiar != null && familiar is GiantEntNPC) {
                        familiar.modifyFarmingReward(fPatch, reward)
                    }

                    var requiredItem = when (fPatch.type) {
                        PatchType.TREE_PATCH -> Items.SECATEURS_5329
                        else -> Items.SPADE_952
                    }
                    if (requiredItem == Items.SECATEURS_5329) {
                        if (inInventory(player, Items.MAGIC_SECATEURS_7409)) {
                            requiredItem = Items.MAGIC_SECATEURS_7409
                        }
                    }
                    val anim = when (requiredItem) {
                        Items.SPADE_952 -> {
                            when (fPatch.type) {
                                PatchType.HERB_PATCH -> Animation(2282)
                                PatchType.FLOWER_PATCH -> Animation(2292)
                                else -> Animation(830)
                            }
                        }
                        Items.SECATEURS_5329 -> if (fPatch.type == PatchType.TREE_PATCH) Animation(2277) else Animation(7227)
                        Items.MAGIC_SECATEURS_7409 -> if (fPatch.type == PatchType.TREE_PATCH) Animation(3340) else Animation(7228)
                        else -> Animation(0)
                    }
                    val sound = when (requiredItem) {
                        Items.SPADE_952 -> Sounds.DIGSPADE_1470
                        Items.SECATEURS_5329 -> Sounds.FARMING_PICK_2437
                        Items.MAGIC_SECATEURS_7409 -> Sounds.FARMING_PICK_2437
                        else -> 0
                    }
                    if (!inInventory(player, requiredItem)) {
                        sendMessage(player, "You lack the needed tool to harvest these crops.")
                        return true
                    }
                    val sendHarvestMessages = if (fPatch.type == PatchType.FLOWER_PATCH) false else true
                    if (sendHarvestMessages && firstHarvest) {
                        sendMessage(player, "You begin to harvest the $patchName.")
                        firstHarvest = false
                    }
                    animate(player, anim)
                    playAudioNearby(player, sound)
                    // TODO: If a flower patch is being harvested, delay the clearing of the
                    // patch until after the animation has played - https://youtu.be/lg4GktlVNUY?t=75
                    delay = 2
                    val extra = content.skill.RichPickings.extra(player, content.skill.Kind.HARVEST, reward.amount) // academy: a Rich pickings bumper harvest's extra crop
                    content.skill.SkillingTasks.gathered(player, content.skill.Kind.HARVEST, reward.id, reward.amount + extra) // academy: the Skilling master's task, before the crop goes to the satchel
                    val rest = content.skill.Satchel.collect(player, reward.id, reward.amount + extra) // academy: the task's crop to the bank with the Skilling master's satchel
                    val left = content.skill.slayer.HerbSack.harvested(player, reward.id, rest) // academy: herbs into a gatherer's sack
                    if (left > 0) addItemOrDrop(player, reward.id, left)
                    content.quest.fairytale.FairytaleListeners.harvested(player) // academy: Martin wants to see something grown before Fairytale II
                    content.quest.gardenoftranquility.GardenOfTranquility.harvested(player, patch) // academy: marigolds for Elstan, onions for Lyra, cabbages for Kragen
                    if (content.skill.skillcapes.SkillcapeFunctions.chance(player, Skills.FARMING, 5)) content.skill.slayer.HerbSack.harvested(player, reward.id, reward.amount).let { if (it > 0) addItemOrDrop(player, reward.id, it) } // academy: the Farming cape, 5% more yield
                    rewardXP(player, Skills.FARMING, plantable.harvestXP * (reward.amount + extra) / reward.amount * content.diary.DiaryPerks.faladorFarming(player)) // academy: and the extra crop's XP; Falador shield 2 and 3 north of Port Sarim
                    if (patch.patch.type in livesBased) {
                        patch.rollLivesDecrement(
                            getDynLevel(player, Skills.FARMING),
                            inInventory(player, Items.MAGIC_SECATEURS_7409) //add ||inEquipment() check when Fairy Tale pt 1 has been implemented
                        )
                    } else {
                        patch.harvestAmt--
                        if (patch.harvestAmt <= 0 && crop == plantable.harvestItem) {
                            patch.clear()
                        }
                        else if (fPatch.type == PatchType.MUSHROOM_PATCH){
                            patch.setCurrentState(patch.getCurrentState() + 1)
                        }
                    }
                    if (patch.cropLives <= 0 || patch.harvestAmt <= 0) content.minigame.dungeoneering.RewardScrolls.harvested(player, fPatch.type, plantable) // academy: the scroll of life
                    if (sendHarvestMessages && (patch.cropLives <= 0 || patch.harvestAmt <= 0)) {
                        sendMessage(player, "The $patchName is now empty.")
                    }
                    return patch.cropLives <= 0 || patch.harvestAmt <= 0
                }
            }
        }
    }

    override fun handle(player: Player?, node: Node?, option: String?): Boolean {
        player ?: return false
        node ?: return false
        val fPatch = FarmingPatch.forObject(node.asScenery())
        fPatch ?: return false
        val patch = fPatch.getPatchFor(player)
        val plantable = patch.plantable
        plantable ?: return false

        if (patch.isWeedy() || patch.isEmptyAndWeeded()) {
            sendMessage(player, "Something seems to have gone wrong here. Report this.")
            return true
        }

        if (!hasSpaceFor(player, Item(plantable.harvestItem)) && content.skill.slayer.HerbSack.harvestRoom(player, plantable.harvestItem) < 1) {
            sendMessage(player, "You don't have enough inventory space to do that.")
            return true
        }

        val pulse = harvestPulse(player, node, plantable.harvestItem) ?: return false
        submitIndividualPulse(player, pulse)

        return true
    }

}

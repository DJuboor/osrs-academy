package content.skill.thieving

import content.skill.skillcapes.SkillcapePerks
import core.api.*
import core.api.utils.WeightBasedTable
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.impl.Animator
import core.game.node.entity.skill.Skills
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items
import core.game.interaction.InteractionListener
import core.game.interaction.IntType
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Sounds
import content.clue.TreasureTrailManager
import core.game.node.entity.npc.NPC

class ThievingListeners : InteractionListener {

    companion object {
        val PICKPOCKET_ANIM = Animation(881,Animator.Priority.HIGH)
        val NPC_ANIM = Animation(422)

        /** Standalone pickpocketing function. For thieving other stuff outside of normal pickpocketing tables. */
        fun pickpocketRoll(player: Player, low: Double, high: Double, table: WeightBasedTable): ArrayList<Item>? {
            // Able to pickpocket
            var successMod = 0.0
            if(SkillcapePerks.isActive(SkillcapePerks.SMOOTH_HANDS, player)) {
                successMod += 25
            }
            if (player.equipment.contains(Items.GLOVES_OF_SILENCE_10075,1)){
                successMod += 3
            }

            val chance = RandomFunction.randomDouble(1.0, 100.0)
            var failThreshold = RandomFunction.getSkillSuccessChance(low, high ,player.skills.getLevel(Skills.THIEVING)) + successMod
            if (content.skill.skillcapes.SkillcapeFunctions.wears(player, Skills.THIEVING)) failThreshold *= 1.1 // academy: OSRS's Thieving cape, 10% more pickpocket successes

            if (chance > failThreshold) {
                // Fail Pickpocket
                return null // Returns a null, different from an empty table.
            } else {
                // Success Pickpocket
                return table.roll() // You could also successfully pickpocket nothing when the table returns a blank array.
            }
        }
    }

    override fun defineListeners() {

        on(IntType.NPC,"pickpocket","pick-pocket"){ player, node ->
            // academy: someone who stands in the world as a shell is the form the player sees (Pollnivneach's bandits and thugs)
            val mark = if (Pickpockets.forID(node.id) != null) node.id else node.asNpc().getShownNPC(player).id
            val pickpocketData = Pickpockets.forID(mark) ?: return@on false
            if (!content.skill.RichPickings.mayUse(player, node)) return@on true // academy: a rich mark is its finder's

            if(player.inCombat()){
                player.sendMessage("You can't pickpocket while in combat.")
                return@on true
            }

            if(player.skills.getLevel(Skills.THIEVING) < pickpocketData.requiredLevel){
                player.sendMessage("You need a Thieving level of ${pickpocketData.requiredLevel} to do that.")
                return@on true
            }

            val table = OsrsPickpockets.table(pickpocketData, player)
            if(!table.canRoll(player)){
                player.sendMessage("You don't have enough inventory space to do that.")
                return@on true
            }

            player.animator.animate(PICKPOCKET_ANIM)
            val effectiveTable = table.excluding(*TreasureTrailManager.getInstance(player).heldSlots())
            val lootTable = pickpocketRoll(player, pickpocketData.low, pickpocketData.high, effectiveTable)
            if(lootTable == null){
                node.asNpc().face(player)
                if ((node as NPC).id in Pickpockets.GNOME.ids) {
                    animate(node, node.properties.attackAnimation)
                } else {
                    animate(node, NPC_ANIM)
                }

                playHurtAudio(player, 20)

                stun(player, pickpocketData.caught)
                content.system.ContainerLoot.caught(player, node.asNpc(), pickpocketData.caught)

                player.impactHandler.manualHit(node.asNpc(),RandomFunction.random(pickpocketData.stunDamageMin,pickpocketData.stunDamageMax + 1),ImpactHandler.HitsplatType.NORMAL)

                node.asNpc().face(null)
            } else {
                playAudioNearby(player, Sounds.PICK_2581)
                player.lock(2)
                content.activity.courtcases.CourtCases.pickpocket(player, pickpocketData)?.let { lootTable.add(it) } // academy: Court Cases' summons (2010)
                content.minigame.roguesden.RoguesDen.doubleLoot(player, lootTable) // academy: rogue equipment doubles the haul (15% a piece worn, always with all five)
                lootTable.forEach { if (!content.skill.slayer.GearPickup.seed(player, it) && !content.skill.Satchel.stolen(player, content.skill.Kind.PICKPOCKET, mark, it)) player.inventory.add(it) } // academy: seeds into the Master's seed box, a task's haul to the bank with the Skilling master's satchel
                platform.market.CoinFlow.into(player, "thieving", lootTable.filter { it.id == 995 }.sumOf { it.amount.toLong() }) // academy: coins into the people
                content.system.ContainerLoot.pickpocket(player, node.asNpc(), lootTable) // academy: the client's Loot Tracker records it under the NPC
                player.skills.addExperience(Skills.THIEVING,pickpocketData.experience)
                content.skill.RichPickings.haul(player, content.skill.Kind.PICKPOCKET, pickpocketData.experience, *lootTable.toTypedArray()) // academy: a Rich pickings bumper, when the mark had no room
                content.skill.SkillingTasks.gathered(player, content.skill.Kind.PICKPOCKET, mark, 1, node) // academy: the Skilling master's task
            }

            return@on true
        }
    }
}

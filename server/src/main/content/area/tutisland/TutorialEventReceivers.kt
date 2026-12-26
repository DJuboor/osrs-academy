package content.area.tutisland

import core.api.getAttribute
import core.api.setAttribute
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import content.skill.fishing.FishingSpot
import content.skill.mining.MiningNode
import content.skill.woodcutting.WoodcuttingNode
import core.api.animate
import core.api.delayScript
import core.api.forceWalk
import core.api.inInventory
import core.api.lock
import core.api.lockInteractions
import core.api.openDialogue
import core.api.playAudio
import core.api.queueScript
import core.api.replaceSlot
import core.api.stopExecuting
import core.game.event.*
import core.game.interaction.QueueStrength
import core.game.node.entity.impl.Animator
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery
import org.rs09.consts.Sounds

/**
 * Event receivers for tutorial island
 * @author Ceikry, Player Name
 */
object TutorialButtonReceiver : EventHook<ButtonClickEvent>
{
    override fun process(entity: Entity, event: ButtonClickEvent) {
        if(entity !is Player) return

        when(getAttribute(entity, "tutorial:stage", 0))
        {
            //character design interface, confirm button
            0 -> if(event.iface == 771 && event.buttonId == 362) {
                TutorialStage.reach(entity, 1)
            }

            //click settings tab SD: 548,24 HD: 746,52
            1 -> if((event.iface == 548 && event.buttonId == 24) || (event.iface == 746 && event.buttonId == 52)) {
                TutorialStage.reach(entity, 2)
            }

            //click inventory tab SD: 548,41 HD: 746,44
            5 -> if((event.iface == 548 && event.buttonId == 41) || (event.iface == 746 && event.buttonId == 44)) {
                TutorialStage.reach(entity, 6)
            }

            //Click skills tab SD: 548,39 HD: 746,42
            10 -> if((event.iface == 548 && event.buttonId == 39) || (event.iface == 746 && event.buttonId == 42)) {
                TutorialStage.reach(entity, 11)
            }

            //Click music tab SD: 548,26 HD: 746,54
            21 -> if((event.iface == 548 && event.buttonId == 26) || (event.iface == 746 && event.buttonId == 54)) {
                TutorialStage.reach(entity, 22)
            }

            //Click emote tab SD: 548,25 HD: 746,53
            23 -> if((event.iface == 548 && event.buttonId == 25) || (event.iface == 746 && event.buttonId == 53)){
                TutorialStage.reach(entity, 24)
            }

            //Click any emote
            24 -> if(event.iface == 464){
                TutorialStage.reach(entity, 25)
            }

            //click run button
            25 -> if(event.iface == 261 && event.buttonId == 3 || event.iface == 750 && event.buttonId == 1){
                TutorialStage.reach(entity, 26)
            }

            //Open quest journal tab SD:548,40 HD:746,43
            27 -> if((event.iface == 548 && event.buttonId == 40) || (event.iface == 746 && event.buttonId == 43)){
                TutorialStage.reach(entity, 28)
            }

            //Open equipment tab SD:548,42 HD:746,45
            45, 46 -> if((event.iface == 548 && event.buttonId == 42) || (event.iface == 746 && event.buttonId == 45)){
                TutorialStage.reach(entity, 46)
            }

            //Open weapon interface SD:548,38 HD:746,41
            49 -> if((event.iface == 548 && event.buttonId == 38) || (event.iface == 746 && event.buttonId == 41)) {
                TutorialStage.reach(entity, 50)
            }

            //Open prayer interface SD:548,43 HD:746,46
            61 -> if((event.iface == 548 && event.buttonId == 43) || (event.iface == 746 && event.buttonId == 46)){
                TutorialStage.reach(entity, 62)
            }

            //Open friends tab SD:548,21 HD:746,49
            63 -> if((event.iface == 548 && event.buttonId == 21) || (event.iface == 746 && event.buttonId == 49)){
                TutorialStage.reach(entity, 64)
            }

            //Open ignore list tab SD:548,22 HD:746,50
            64 -> if((event.iface == 548 && event.buttonId == 22) || (event.iface == 746 && event.buttonId == 50)){
                TutorialStage.reach(entity, 65)
            }

            //Open magic tab SD:548,44 HD:746,47
            68 -> if((event.iface == 548 && event.buttonId == 44) || (event.iface == 746 && event.buttonId == 47)){
                TutorialStage.reach(entity, 69)
            }
        }
    }
}

object TutorialInteractionReceiver : EventHook<InteractionEvent>
{
    override fun process(entity: Entity, event: InteractionEvent) {
        if(entity !is Player) return

        when(getAttribute(entity, "tutorial:stage", 0))
        {
            //Click on tree and start chopping
            6 -> if((WoodcuttingNode.forId(event.target.id)?.identifier ?: -1) == 1.toByte())
            {
                TutorialStage.reach(entity, 7)
            }

            //Click on fishing spot to start fishing
            12 -> if(FishingSpot.forId(event.target.id) != null)
            {
                TutorialStage.reach(entity, 13)
            }

            //A rock before there is a pickaxe: the chat, where mining says so, is under the hint
            in 31..34 -> if (MiningNode.forId(event.target.id) != null && event.option == "mine") {
                openDialogue(entity, IslandNote("You are not ready to mine yet. Please follow the tutorial and you'll be mining in no time."))
            }

            //Mine rock - Tin
            35 -> if(MiningNode.forId(event.target.id)?.identifier?.equals(2.toByte()) == true && event.option == "mine"){
                TutorialStage.reach(entity, 36)
            }

            //Equip bronze dagger
            46 -> if(event.target.id == Items.BRONZE_DAGGER_1205 && event.option == "equip"){
                TutorialStage.reach(entity, 47)
            }

            //Equip sword and shield
            48 -> {
                if(event.target.id == Items.BRONZE_SWORD_1277 && event.option == "equip"){
                    setAttribute(entity, "/save:tutorial:sword", true)
                }
                else if(event.target.id == Items.WOODEN_SHIELD_1171 && event.option == "equip"){
                    setAttribute(entity, "/save:tutorial:shield", true)
                }
                if(getAttribute(entity, "tutorial:shield",false) && getAttribute(entity, "tutorial:sword",false))
                {
                    TutorialStage.reach(entity, 49)
                }
            }

            //Attack rat
            51 -> if(event.target.id == NPCs.GIANT_RAT_86 && event.option == "attack") {
                TutorialStage.reach(entity, 52)
            }

            //Use bar on anvil: the anvils' Smith (server/tools/cache Edits.kt ANVILS) opens it as the bar does
            41 -> if(event.target.id == 2783 && event.option == "smith" && inInventory(entity, Items.BRONZE_BAR_2349)) { // academy: Smith
                TutorialStage.reach(entity, 42)
            }

            //Open bank
            56 -> if(event.target.name.contains("booth", true) && (event.option == "use" || event.option == "open") || event.target.name == "Banker" && event.option == "bank"){ // academy: booths say Open (server/tools/cache Edits.kt)
                TutorialStage.reach(entity, 57)
            }
        }
    }
}

object TutorialResourceReceiver : EventHook<ResourceProducedEvent>
{
    override fun process(entity: Entity, event: ResourceProducedEvent) {
        if(entity !is Player) return

        when(getAttribute(entity, "tutorial:stage", 0))
        {
            //Gather some logs
            7 -> if(event.itemId == Items.LOGS_1511)
            {
                TutorialStage.reach(entity, 8)
            }

            //Catch some raw shrimp
            13 -> if(event.itemId == Items.RAW_SHRIMPS_317)
            {
                TutorialStage.reach(entity, 14)
            }

            //Make some bread dough
            19 -> if(event.itemId == Items.BREAD_DOUGH_2307) {
                TutorialStage.reach(entity, 20)
            }

            //Mine some tin ore
            36 -> if(event.itemId == Items.TIN_ORE_438){
                TutorialStage.reach(entity, 37)
            }

            //Mine some copper ore
            37 -> if(event.itemId == Items.COPPER_ORE_436){
                TutorialStage.reach(entity, 38)
            }

            //Make a bronze bar
            38 -> if(event.itemId == Items.BRONZE_BAR_2349){
                TutorialStage.reach(entity, 40)
            }

            //Make a bronze dagger
            42 -> if(event.itemId == Items.BRONZE_DAGGER_1205){
                TutorialStage.reach(entity, 43)
            }
        }
    }
}

object TutorialFireReceiver : EventHook<LitFireEvent>
{
    override fun process(entity: Entity, event: LitFireEvent) {
        if(entity !is Player) return

        when(getAttribute(entity, "tutorial:stage", 0))
        {
            8, 9 -> { // academy: logs' Light (server/tools/cache Edits.kt) lights the fire without stage 8's tinderbox-on-logs
                TutorialStage.reach(entity, 10)
            }

            //A fire to cook the shrimp on
            14 -> {
                setAttribute(entity, "tutorial:fire", true)
                sendStageDialog(entity)
            }
        }
    }
}

object TutorialUseWithReceiver : EventHook<UseWithEvent>
{
    override fun process(entity: Entity, event: UseWithEvent) {
        if(entity !is Player) return


        when(getAttribute(entity, "tutorial:stage", 0))
        {
            //Start lighting a fire
            8 -> if(event.used == Items.TINDERBOX_590 && event.with == Items.LOGS_1511) {
                TutorialStage.reach(entity, 9)
            }

            //Use bar on anvil
            41 -> if(event.used == Items.BRONZE_BAR_2349 && event.with == 2783) {
                TutorialStage.reach(entity, 42)
            }
        }
    }
}

object TutorialKillReceiver : EventHook<NPCKillEvent>
{
    override fun process(entity: Entity, event: NPCKillEvent) {
        if(entity !is Player) return

        when(getAttribute(entity, "tutorial:stage", 0))
        {
            52 -> if(event.npc.id == NPCs.GIANT_RAT_86){
                TutorialStage.reach(entity, 53)
            }

            54 -> if(event.npc.id == NPCs.GIANT_RAT_86){
                TutorialStage.reach(entity, 55)
            }

            70 -> if(event.npc.id == NPCs.CHICKEN_41){
                TutorialStage.reach(entity, 71)
            }
        }
    }
}

/** Moves the fighting steps' arrow as the fight, the rats and the other players do, and ends a wait the player walked away from. */
object TutorialTargetArrow : EventHook<TickEvent>
{
    override fun process(entity: Entity, event: TickEvent) {
        if(entity !is Player) return
        TutorialStage.pointAtTarget(entity)
        TutorialStage.backIfLeft(entity)
    }
}

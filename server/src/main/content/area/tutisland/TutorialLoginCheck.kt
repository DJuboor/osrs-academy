package content.area.tutisland

import core.api.*
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld

/**
 * Login listener that checks for tutorial completion and loads the current tutorial stage
 * @author Ceikry
 */
class TutorialLoginCheck : LoginListener {
    companion object {
        /** A new character's total level: every skill at 1 but Hitpoints at 10. */
        val NEW_TOTAL = core.game.node.entity.skill.Skills.NUM_SKILLS - 1 + 10
    }

    override fun login(player: Player) {
        if(!getAttribute(player, "tutorial:complete", false)) {
            //Disable need to do tutorial for anyone who has already started their account (gained levels or using it as a mule)
            // academy: past a new character's total (every skill 1, Hitpoints 10): 33 before Dungeoneering made it 34, and
            // every new character then counted as used, kept the island's tile and missed the tutorial
            if(getAttribute(player, "tutorial:stage", 0) == 0 && (player.skills.totalLevel > NEW_TOTAL || player.bank.itemCount() > 0 || player.inventory.itemCount() > 0)){
                setAttribute(player, "/save:tutorial:complete", true)
                platform.scaling.StartingCoins.grant(player) // academy: the starting_coins dial, banked as the tutorial ends
                content.quest.QuestsComplete.complete(player) // academy: the quests_complete dial, as the tutorial ends
                return
            }
            GameWorld.Pulser.submit(object : Pulse(2) {
                override fun pulse(): Boolean {
                    // academy: a Beta character starts where its tests do, in Lumbridge past the tutorial as a standard account
                    // (a player's report); the island's character design and its mouse question never show there. So does
                    // a Questing character, as OSRS's speedrunning worlds skip the tutorial
                    if (platform.beta.Beta.on || content.minigame.questing.Questing.on) { platform.agent.Tutorial.skip(player); return true }
                    TutorialStage.load(player, getAttribute(player, "tutorial:stage", 0), true)
                    return true
                }
            })
        }
    }
}
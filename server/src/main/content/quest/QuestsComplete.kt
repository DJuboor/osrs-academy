package content.quest

import content.quest.plaguecity.PlagueCityListeners
import content.quest.shieldofarrav.ShieldofArrav
import core.api.LoginListener
import core.api.getAttribute
import core.api.setAttribute
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.tools.RandomFunction

/**
 * The quests_complete dial (on in the Express preset): an account past Tutorial Island has every quest it hasn't
 * finished set to complete, quietly: no reward screen, XP or items, only the stage (what a quest unlocks is read from
 * the stage). It runs at login and as the tutorial ends ([complete]); quests shipped later complete at the next login.
 *
 * What a quest unlocks outside its stage comes with it: Herblore at level [HERBLORE] where it is lower (Druidic Ritual
 * is what starts the skill, and with the quest done and Herblore at 1 nothing could be made: level 5),
 * the Ardougne Teleport, which Plague City's reward scroll teaches, and Keldagrim as visited, which The
 * Giant Dwarf's finish records, the ancient hymnal as read (the Ancient Curses), and a Shield of Arrav gang, picked at random where the account is in neither, so one
 * gang's hideout door opens. Checked at every login,
 * so accounts the dial completed earlier get them too. The other attributes a quest's finish() sets are its rewards
 * (items, wishes, a tome owed).
 */
class QuestsComplete : LoginListener {
    override fun login(player: Player) = complete(player)

    companion object {
        /** The Herblore level an account whose quests the dial completed starts from. */
        const val HERBLORE = 5

        @JvmStatic fun complete(player: Player) {
            // the Questing world plays Express's rules with every quest still to do
            if (platform.scaling.Preset.dials["quests_complete"] != true || player.isArtificial || content.minigame.questing.Questing.on) return
            if (!getAttribute(player, "tutorial:complete", false)) return
            if (player.skills.getStaticLevel(core.game.node.entity.skill.Skills.HERBLORE) < HERBLORE) {
                player.skills.setStaticLevel(core.game.node.entity.skill.Skills.HERBLORE, HERBLORE)
            }
            setAttribute(player, PlagueCityListeners.ARDOUGNE_TELE_ATTRIBUTE, true)
            // The Giant Dwarf's finish: the Keldagrim carts ask for a visit, not the quest
            setAttribute(player, "/save:keldagrim-visited", true)
            // The Temple at Senntisten's hymnal, read: the Altar of Zaros gives the curses
            setAttribute(player, content.skill.prayer.AncientCurses.ATTR_HYMNAL, true)
            if (!ShieldofArrav.isPhoenix(player) && !ShieldofArrav.isBlackArm(player)) {
                if (RandomFunction.random(2) == 0) ShieldofArrav.setPhoenix(player) else ShieldofArrav.setBlackArm(player)
            }
            content.quest.mourningsendpartii.LightTemple.solve(player) // Mourning's End Part II: the light as its solver leaves it
            val repo = player.questRepository
            var changed = false
            for (quest in QuestRepository.getQuests().values) {
                if (repo.getStage(quest) < 100) { repo.setStageNonmonotonic(quest, 100); changed = true }
            }
            if (!changed) return
            repo.syncPoints()
            repo.syncronizeTab(player)
        }
    }
}

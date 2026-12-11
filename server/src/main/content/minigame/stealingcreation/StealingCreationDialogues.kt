package content.minigame.stealingcreation

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.tools.END_DIALOGUE

/** The mystics of the camp and the bases. */
class StealingCreationDialogues : InteractionListener {
    override fun defineListeners() {
        on(StealingCreation.HEAD_MYSTIC, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, HeadMysticDialogue(), node as NPC)
            return@on true
        }
        on(StealingCreation.REWARDS_MYSTIC, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, RewardsMysticDialogue(), node as NPC)
            return@on true
        }
        on(StealingCreation.REWARDS_MYSTIC, IntType.NPC, "exchange") { player, node ->
            StealingCreationShop.open(player)
            return@on true
        }
        on(StealingCreation.BASE_MYSTICS, IntType.NPC, "talk-to", "show-clay") { player, node ->
            val game = StealingCreationGame.of(player) ?: return@on true
            if (game.teamOf(player) != game.teamAt(node.location)) {
                sendNPCDialogue(player, node.id, "You're not on this team. Get out of our base.")
                return@on true
            }
            player.skills.heal(player.skills.maximumLifepoints)
            openDialogue(player, BaseMysticDialogue(game), node as NPC)
            return@on true
        }
    }
}

class HeadMysticDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { npcl(FacialExpression.FRIENDLY, "Greetings. Have you come to help us gather sacred clay?"); stage = 1 }
            1 -> { options("What is this place?", "How do I play?", "What do I get for it?", "Goodbye."); stage = 2 }
            2 -> when (buttonID) {
                1 -> { playerl("What is this place?"); stage = 10 }
                2 -> { playerl("How do I play?"); stage = 20 }
                3 -> { playerl("What do I get for it?"); stage = 30 }
                else -> { playerl("Goodbye."); stage = END_DIALOGUE }
            }
            10 -> { npcl(FacialExpression.FRIENDLY, "This is the camp of the Order of the Mystics. Beyond the portals lies an arena of sacred clay, the very substance the gods used to build this world."); stage = 11 }
            11 -> { npcl(FacialExpression.FRIENDLY, "We send two teams in to gather it. The team that returns with the most has done the Order the greater service."); stage = 1 }
            20 -> { npcl(FacialExpression.FRIENDLY, "Climb a stile into one of the two waiting areas; the west is the blue team, the east the red. You may bring nothing with you. ${if (StealingCreationLobby.solo()) "Once anyone is waiting" else "When both teams have ${StealingCreation.MIN_TEAM} players"} the game begins two minutes later."); stage = 21 }
            21 -> { npcl(FacialExpression.FRIENDLY, "Inside, gather clay from the rocks, trees, pools and swarms, shape it at a creation kiln into tools, weapons, armour and food, and deposit it at your base's table. Each step earns your team points."); stage = 22 }
            22 -> { npcl(FacialExpression.FRIENDLY, "The other team will try to stop you. It is a safe game: you lose only what you carry in the arena. After twenty minutes the portal brings you back here."); stage = 1 }
            30 -> { npcl(FacialExpression.FRIENDLY, "Your score becomes reward points, and the Rewards mystic in the hut to the east trades them for volatile and morphic tools and sacred clay armour. They lend you twice the experience while their charge lasts."); stage = 1 }
        }
    }
}

/** The base mystic: heals, and tells you what clay is left in the arena. */
class BaseMysticDialogue(val game: StealingCreationGame) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { npcl(FacialExpression.FRIENDLY, "There, you are healed. Your team has ${game.teamScore(game.teamOf(player!!))} points and you have ${game.score(player!!)}. Shall I tell you what clay remains?"); stage = 1 }
            1 -> { options("Yes, what clay is left?", "No thanks."); stage = 2 }
            2 -> when (buttonID) {
                1 -> { npcl(FacialExpression.FRIENDLY, game.remainingClayReport()); stage = END_DIALOGUE }
                else -> stage = END_DIALOGUE.also { end() }
            }
        }
    }
}

/** The Rewards mystic: a word on your points, then the shop window ([StealingCreationShop]). */
class RewardsMysticDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val points = getAttribute(player!!, StealingCreation.REWARD_POINTS, 0)
        when (stage) {
            0 -> { npcl(FacialExpression.FRIENDLY, "You have $points reward point${if (points == 1) "" else "s"}. Would you like to exchange them?"); stage = 1 }
            1 -> { options("Yes, show me the rewards.", "How do I earn points?", "No thanks."); stage = 2 }
            2 -> when (buttonID) {
                1 -> { end(); StealingCreationShop.open(player!!) }
                2 -> { npcl(FacialExpression.FRIENDLY, "Play a game of Stealing Creation. Every thousand points you score in the arena is a reward point, up to twenty; the best scores earn a few more. Come to me straight after a game."); stage = END_DIALOGUE }
                else -> { stage = END_DIALOGUE; end() }
            }
        }
    }
}

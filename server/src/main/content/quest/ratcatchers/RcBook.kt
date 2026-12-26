package content.quest.ratcatchers

import content.quest.WikiTranscript
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player

/**
 * Ratcatchers' dialogue: the RuneScape Wiki's Transcript:Rat Catchers, the 2005 text (the OSRS transcript is the 2024
 * rewrite), and the transcripts of its NPCs.
 */
class RcBook(fileName: String) : WikiTranscript(fileName) {
    companion object {
        /** The quest's transcript. */
        val QUEST = RcBook("ratcatchers.wikitext")
        /** The NPCs' own transcripts (OSRS wiki Transcript:<NPC>), each top heading prefixed "<NPC>: "; "Historical dialogue" is the text before the 2024 rewrite. */
        val NPCS = RcBook("ratcatchers_npcs.wikitext")
    }

    /** The transcript writes the hero as "Player" and "[player name]". */
    override fun name(player: Player, text: String) = text.replace("[player name]", "Player").replace(Regex("\\bPlayer\\b"), player.username.replaceFirstChar { it.uppercase() })

    override fun expression(text: String): FacialExpression = when {
        text.startsWith("*Aside*") -> FacialExpression.HALF_THINKING
        text.split(" ").any { it.length >= 4 && it.any(Char::isLetter) && it == it.uppercase() } -> FacialExpression.ANGRY
        text.endsWith("?") -> FacialExpression.HALF_ASKING
        text.endsWith("!") -> FacialExpression.HAPPY
        else -> FacialExpression.NEUTRAL
    }
}

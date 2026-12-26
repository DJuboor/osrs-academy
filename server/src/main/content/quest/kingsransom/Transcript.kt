package content.quest.kingsransom

import content.quest.WikiTranscript
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player

/** King's Ransom's dialogue: the OSRS wiki's transcript of the quest. */
object Transcript : WikiTranscript("kings_ransom.wikitext") {
    override fun name(player: Player, text: String) = text.replace("[player name]", player.username.replaceFirstChar { it.uppercase() })

    override fun expression(text: String): FacialExpression = when {
        text.split(" ").any { it.length >= 4 && it.any(Char::isLetter) && it == it.uppercase() } -> FacialExpression.ANGRY
        text.endsWith("?") -> FacialExpression.HALF_ASKING
        else -> FacialExpression.NEUTRAL
    }
}

package content.area.polypore

import core.api.openDialogue
import core.api.openNpcShop
import core.game.dialogue.DialogueBuilder
import core.game.dialogue.DialogueBuilderFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener

/**
 * Talk-to for the Merchant and the Ramokee Skinweaver. No transcript of either survives (the wiki's transcript pages
 * are empty); the lines are the wiki's own accounts of what they say, January 2012's Merchant page (his house in a warm
 * land, his Darling's illness, his wandering and "Ladyship"; what he stores) and the Skinweaver's of 2013 (she made
 * the creatures out of the fungi, left a role her tribe gave her, found fungi by Zanaris's fairy rings, and could strip
 * flesh from bone with a thought).
 */
class PolyporeTalk : InteractionListener {
    override fun defineListeners() {
        on(Polypore.MERCHANT, IntType.NPC, "talk-to") { player, npc -> openDialogue(player, Merchant(), npc); true }
        on(Polypore.SKINWEAVER, IntType.NPC, "talk-to") { player, npc -> openDialogue(player, Skinweaver(), npc); true }
    }

    /** The Skinweaver sits inside her throne, which closes every tile beside her: she is talked to from before it. */
    override fun defineDestinationOverrides() {
        setDest(IntType.NPC, intArrayOf(Polypore.SKINWEAVER), "talk-to") { _, _ -> Polypore.BEFORE_THRONE }
    }

    private class Merchant : DialogueBuilderFile() {
        override fun create(b: DialogueBuilder) {
            b.defaultDialogue().npcl(FacialExpression.ASKING, "Visitors! Ladyship's visitors need jugs, and webs, and needles. I have them all.")
                .options().let { o ->
                    o.option("Who are you?")
                        .npcl(FacialExpression.SAD, "Once I lived in a little house in a warm land, with my Darling.")
                        .npcl(FacialExpression.SAD, "Then Darling grew ill, and Darling died. And I wandered off, far, far away.")
                        .npcl(FacialExpression.HAPPY, "Then I found Ladyship. Now I work for Ladyship.").end()
                    o.option("What do you sell?").endWith { _, player -> openNpcShop(player, Polypore.MERCHANT) }
                    o.option("Can you keep things for me?")
                        .npcl(FacialExpression.NEUTRAL, "Flakes, spores and one jug of neem oil: the fullest jug you have. Exchange them with me, and take them back whenever you like.")
                        .endWith { _, player -> PolyporeItems.exchange(player) }
                    o.option("Goodbye.").playerl(FacialExpression.NEUTRAL, "Goodbye.").end()
                }
        }
    }

    private class Skinweaver : DialogueBuilderFile() {
        override fun create(b: DialogueBuilder) {
            b.defaultDialogue().npcl(FacialExpression.NEUTRAL, "You have come a long way down. Do you like my creatures?")
                .options().let { o ->
                    o.option("Who are you?")
                        .npcl(FacialExpression.NEUTRAL, "A ramokee. My tribe gave me a role when I was born, and I never wanted it. So I left.")
                        .npcl(FacialExpression.HAPPY, "I found the fungi by the fairy rings of Zanaris, and I have not let them go since.").end()
                    o.option("What is this place?")
                        .npcl(FacialExpression.NEUTRAL, "Mine. I was bored, so I gave the fungi here bodies: rodents, mages, grifolaroos, beasts. They grow stronger the deeper you go.").end()
                    o.option("Can I fight you?")
                        .npcl(FacialExpression.ANGRY, "You could try. I can strip the flesh from your bones with a thought.").end()
                    o.option("Goodbye.").playerl(FacialExpression.NEUTRAL, "Goodbye.").end()
                }
        }
    }
}

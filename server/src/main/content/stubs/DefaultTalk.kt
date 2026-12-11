package content.stubs

import core.api.sendMessage
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.shops.Shops
import core.tools.END_DIALOGUE
import core.tools.START_DIALOGUE

/**
 * Talk-to on an NPC that has no dialogue of its own (rule F1): a shopkeeper offers the shop, everyone else answers
 * with a line for what they are (by name, then by where they stand). Called from NPCTalkListener's fall-through only,
 * so an NPC with a real dialogue never reaches it.
 */
object DefaultTalk {
    enum class Kind(vararg val lines: Pair<String, String>) {
        GUARD(
            "Hello there." to "Move along, citizen. I'm on duty.",
            "Anything happening?" to "All quiet. Let's keep it that way.",
            "What are you guarding?" to "That's none of your concern. Keep out of trouble."
        ),
        GOBLIN(
            "Hello." to "Go away, human! Goblin busy.",
            "How are you?" to "Me hungry. You bring food? No? Then stop bothering goblin.",
            "Nice armour." to "Is best armour! Big High War God say so."
        ),
        CAVE_GOBLIN(
            "Hello." to "Hello, surface-dweller! It's still strange to see your kind down here.",
            "How are you?" to "Busy, busy. The council always has something that needs doing.",
            "What is this place?" to "This is Dorgesh-Kaan. Mind the lamps, and don't touch the wiring."
        ),
        DWARF(
            "Hello." to "Aye, hello. Mind where you're walking, tall one.",
            "How's business?" to "The Consortium takes its share and leaves us the dust. Same as ever.",
            "What do you do here?" to "I work, like any honest dwarf. You should try it."
        ),
        GNOME(
            "Hello." to "Hello, tall person. Careful where you put those big feet.",
            "How are you?" to "Can't complain. The tree is healthy and so am I.",
            "Nice place you have here." to "The Grand Tree looks after us all. Enjoy your stay."
        ),
        PIRATE(
            "Hello." to "Arr! What be ye wantin', landlubber?",
            "Nice day for sailing." to "Any day's a fine day with rum in the hold.",
            "Got any treasure?" to "If I did, I'd not be tellin' the likes of ye."
        ),
        FARMER(
            "Hello." to "Afternoon. Mind the crops, won't you?",
            "How's the harvest?" to "Could be better, could be worse. It's the weeds that get you.",
            "Any advice for a farmer?" to "Water them, weed them, and don't let anything eat them."
        ),
        HOLY(
            "Hello." to "Blessings upon you, traveller.",
            "Can you heal me?" to "I can only offer you a prayer. Go in peace.",
            "What do you do here?" to "I tend to the faithful, and to my devotions."
        ),
        OGRE(
            "Hello." to "What you want, little thing? Go away before me squish you.",
            "Nice club." to "Is for bashing. You want see how it work?",
            "How are you?" to "Me hungry. You look like snack."
        ),
        TZHAAR(
            "Hello." to "Can I help you JalYt-Ket-Xo-Mej?",
            "What did you call me?" to "You are JalYt: soft-skin. It is what you are.",
            "Nice place." to "The heat of the mountain is life. Do not fall in the lava, JalYt."
        ),
        FREMENNIK(
            "Hello." to "Greetings, outlander.",
            "How is life here?" to "Hard, cold and honest. We would have it no other way.",
            "Any news?" to "The fishing is poor and the taxes are high. That is the news every day."
        ),
        DESERT(
            "Hello." to "Greetings, stranger. Stay out of the sun if you value your skin.",
            "How are you?" to "Thirsty. Everyone here is thirsty.",
            "Any news?" to "Sand, wind and more sand. Nothing changes in the desert."
        ),
        VILLAIN(
            "Hello." to "What are you looking at?",
            "How are you?" to "None of your business. Clear off.",
            "Nice place." to "Keep your nose out and you might keep it on your face."
        ),
        CITIZEN(
            "Hello." to "Hello there. Lovely to meet you.",
            "How are you?" to "I'm fine, thank you for asking.",
            "Any news?" to "Nothing you won't hear at the inn. Good day to you.",
            "Hello." to "I'm a little busy at the moment, sorry."
        ),
        ANIMAL,
        SILENT
    }

    private val animals = setOf("sheep", "camel", "ugthanki", "monkey", "penguin", "drain pipe", "clay golem", "bones")
    private val regions = mapOf(
        11422 to Kind.DWARF, 11423 to Kind.DWARF, 11678 to Kind.DWARF, 11679 to Kind.DWARF, 11421 to Kind.DWARF,
        10834 to Kind.CAVE_GOBLIN, 10835 to Kind.CAVE_GOBLIN,
        10044 to Kind.FREMENNIK, 10300 to Kind.FREMENNIK, 9531 to Kind.FREMENNIK, 9532 to Kind.FREMENNIK,
        9275 to Kind.FREMENNIK, 10553 to Kind.FREMENNIK, 10297 to Kind.FREMENNIK,
        9775 to Kind.OGRE, 10033 to Kind.OGRE, 10289 to Kind.OGRE,
        9781 to Kind.GNOME, 9782 to Kind.GNOME, 9526 to Kind.GNOME, 9525 to Kind.GNOME, 10033 to Kind.OGRE,
        13358 to Kind.DESERT, 13357 to Kind.DESERT, 12590 to Kind.DESERT, 13105 to Kind.DESERT, 13613 to Kind.DESERT, 13614 to Kind.DESERT,
        9808 to Kind.TZHAAR, 9552 to Kind.TZHAAR
    )

    @JvmStatic fun kind(name: String, regionId: Int): Kind {
        val n = name.lowercase()
        return when {
            n == "null" || n.isBlank() -> Kind.SILENT
            n in animals || n.endsWith(" cat") || n.endsWith("the camel") -> Kind.ANIMAL
            "cave goblin" in n -> Kind.CAVE_GOBLIN
            "goblin" in n -> Kind.GOBLIN
            "ogre" in n -> Kind.OGRE
            "tzhaar" in n -> Kind.TZHAAR
            "guard" in n || "doorman" in n || "gatekeeper" in n || n.startsWith("private ") || "soldier" in n -> Kind.GUARD
            "dwar" in n -> Kind.DWARF
            "gnome" in n -> Kind.GNOME
            "pirate" in n -> Kind.PIRATE
            "farmer" in n || "gardener" in n -> Kind.FARMER
            "priest" in n || "monk" in n || n.startsWith("brother ") -> Kind.HOLY
            "bandit" in n || "thug" in n || "mourner" in n || "h.a.m." in n || "black knight" in n || "gang" in n -> Kind.VILLAIN
            "slave" in n || "camp dweller" in n -> Kind.DESERT
            else -> regions[regionId] ?: Kind.CITIZEN
        }
    }

    /** Answers a Talk-to nothing else took. Always true: no Talk-to is silent. */
    @JvmStatic fun talk(player: Player, npc: NPC): Boolean {
        val shop = Shops.shopsByNpc[npc.id]
        if (shop != null) {
            player.dialogueInterpreter.open(ShopTalk(), npc)
            return true
        }
        when (val kind = kind(npc.name, npc.location.regionId)) {
            Kind.SILENT -> sendMessage(player, "They don't seem interested in talking.")
            Kind.ANIMAL -> sendMessage(player, "The ${npc.name.lowercase()} doesn't seem to have much to say.")
            else -> player.dialogueInterpreter.open(Line(kind.lines.random()), npc)
        }
        return true
    }

    /** Trade on an NPC with no shop: their own dialogue where they have one, else the default line. */
    @JvmStatic fun noShop(player: Player, npc: NPC): Boolean = player.dialogueInterpreter.open(npc.id, npc) || talk(player, npc)

    class Line(private val line: Pair<String, String>) : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                START_DIALOGUE -> playerl(FacialExpression.FRIENDLY, line.first).also { stage++ }
                1 -> npcl(FacialExpression.NEUTRAL, line.second).also { stage = END_DIALOGUE }
            }
        }
    }

    /** A shopkeeper with Trade but no Talk dialogue: the stock 2009 greeting, then the shop. */
    class ShopTalk : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                START_DIALOGUE -> npcl(FacialExpression.FRIENDLY, "Can I help you at all?").also { stage++ }
                1 -> options("Yes please. What are you selling?", "No thanks.").also { stage++ }
                2 -> {
                    end()
                    if (buttonID == 1) Shops.shopsByNpc[npc!!.id]?.openFor(player!!)
                }
            }
        }
    }
}

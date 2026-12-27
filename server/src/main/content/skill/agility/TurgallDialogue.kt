package content.skill.agility

import content.skill.agility.DorgeshKaanCourse.Companion.AGILITY
import content.skill.agility.DorgeshKaanCourse.Companion.ATTR_OUT
import content.skill.agility.DorgeshKaanCourse.Companion.DELICATE
import content.skill.agility.DorgeshKaanCourse.Companion.GRAPPLE
import content.skill.agility.DorgeshKaanCourse.Companion.HEAVY
import core.api.*
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery

/**
 * Turgall, who keeps the new power station going: the Dorgesh-Kaan agility course's parts (DorgeshKaanCourse). His words
 * are the OSRS wiki's Transcript:Turgall, the course's 2007 dialogue (the 2011 Help option and its shorter chat left
 * out): he asks for one heavy and one delicate part, keeps asking for a part until it comes, then asks for another of
 * that kind at random; takes broken parts; pays the course's bonus on delivery. He gives his spanner with the first
 * "Okay!" (the 2009 wiki: "Complete the conversation in order to receive the spanner").
 */
@Initializable
class TurgallDialogue(player: Player? = null) : DialoguePlugin(player) {
    private var part = -1

    override fun open(vararg args: Any?): Boolean {
        npc = args[0] as NPC
        val used = args.getOrNull(1) as? Int
        if (used != null && (used in HEAVY || used in DELICATE) && used != request(player, HEAVY) && used != request(player, DELICATE)) {
            npcl(FacialExpression.NEUTRAL, "Thanks, but I've got plenty of those. At the moment I need a ${wants(player)}.").also { stage = END }
            return true
        }
        part = listOf(request(player, HEAVY), request(player, DELICATE)).firstOrNull { inInventory(player, it) } ?: -1
        val broken = (HEAVY + DELICATE).sumOf { amountInInventory(player, it + 1) }
        if (broken > 0) {
            for (p in HEAVY + DELICATE) amountInInventory(player, p + 1).takeIf { it > 0 }?.let { removeItem(player, core.game.node.item.Item(p + 1, it)) }
            npcl(FacialExpression.NEUTRAL, if (broken == 1) "Oh, look at that broken part. Let me take it off you." else "Oh, look at those broken parts. Let me take them off you.")
            stage = if (part != -1) DELIVER else GREET
            return true
        }
        if (part != -1) deliver() else greet()
        return true
    }

    private fun greet() = npcl(FacialExpression.NEUTRAL, "Oh! Hello, surface-dweller. Do you think you could help me?").also { stage = 1 }

    private fun deliver() = playerl(FacialExpression.HAPPY, "I've got the ${partName(part)}!").also { stage = 51 }

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        when (stage) {
            GREET -> greet()
            DELIVER -> deliver()
            1 -> options("What help?", "What is this place?", "Why are there cables all over the cavern?", "Goodbye.").also { stage = 2 }
            2 -> when (buttonId) {
                1 -> playerl(FacialExpression.ASKING, "What help?").also { stage = 10 }
                2 -> place()
                3 -> cables()
                else -> bye()
            }
            10 -> npcl(FacialExpression.NEUTRAL, "This power station keeps breaking. I can fix it easily with parts from the old power generator on the other side of the cavern, but that's not easy to get to.").also { stage++ }
            11 -> npcl(FacialExpression.ASKING, "Do you think you could get something from there for me?").also { stage++ }
            12 -> options("Okay", "Get it yourself!").also { stage++ }
            13 -> when (buttonId) {
                1 -> playerl(FacialExpression.HAPPY, "Okay!").also { stage = 14 }
                else -> playerl(FacialExpression.ANNOYED, "Get it youself!").also { stage = 15 }
            }
            14 -> {
                setAttribute(player, ATTR_HELPING, true)
                if (!inInventory(player, Items.SPANNER_10975) && !inBank(player, Items.SPANNER_10975)) addItemOrDrop(player, Items.SPANNER_10975)
                npcl(FacialExpression.HAPPY, "Excellent! Now, at the moment, I need a ${wants(player)}. If you could get either one I'd appreciate it.").also { stage = END }
            }
            15 -> npcl(FacialExpression.NEUTRAL, "Alright, I'm sure someone else will help me.").also { stage = END }
            20 -> npcl(FacialExpression.NEUTRAL, "Oh, this is, um, the power station. It converts heat from the lava into magical energy, which powers the lights in the city.").also { stage++ }
            21 -> options("How does it work?", "Why is it outside the city?", "Why are there cables all over the cavern?", "Goodbye.").also { stage++ }
            22 -> when (buttonId) {
                1 -> playerl(FacialExpression.ASKING, "How does it work?").also { stage = 23 }
                2 -> playerl(FacialExpression.ASKING, "Why is it outside the city?").also { stage = 26 }
                3 -> cables()
                else -> bye()
            }
            23 -> npcl(FacialExpression.HAPPY, "By magic!").also { stage++ }
            24 -> npcl(FacialExpression.NEUTRAL, "The lava heats water into steam, which drives a turbine around. The turbine contains magical stones.").also { stage++ }
            25 -> npcl(FacialExpression.NEUTRAL, "As the magical stones rotate they generate a magical current in the conductor cables, and that powers the light!").also { stage = 21 }
            26 -> npcl(FacialExpression.NEUTRAL, "We're hardly going to let flowing lava inside the city, are we?").also { stage++ }
            27 -> npcl(FacialExpression.NEUTRAL, "But don't worry, it's quite safe. The creatures on the cavern floor can't get up here.").also { stage = 21 }
            30 -> npcl(FacialExpression.NEUTRAL, "Oh...they deliver power from the old power station.").also { stage++ }
            31 -> npcl(FacialExpression.NEUTRAL, "There was an accident with that power station and it stopped working, so we set this one up instead.").also { stage++ }
            32 -> options("What is this place?", "Goodbye.").also { stage++ }
            33 -> if (buttonId == 1) place() else bye()
            40 -> npcl(FacialExpression.NEUTRAL, "Oh, er, bye.").also { stage = END }
            51 -> npcl(FacialExpression.ASKING, "Oh? How did you get across the cavern?").also { stage++ }
            52 -> if (part in HEAVY) playerl(FacialExpression.NEUTRAL, "I got there and back by balancing on cables and things.").also { stage++ }
                  else playerl(FacialExpression.NEUTRAL, "I got there and back by swinging across the cavern with a crossbow.").also { stage++ }
            53 -> {
                if (removeItem(player, part)) paid(player, part)
                npcl(FacialExpression.HAPPY, "Oh, well, I'll give you a few tips about how to do that more easily.").also { stage++ }
            }
            54 -> options("Do you need any more help?", "What is this place?", "Why are there cables all over the cavern?", "Goodbye.").also { stage++ }
            55 -> when (buttonId) {
                1 -> playerl(FacialExpression.ASKING, "Do you need any more help?").also { stage = 56 }
                2 -> place()
                3 -> cables()
                else -> bye()
            }
            56 -> npcl(FacialExpression.NEUTRAL, "I always need more help. This power station is always breaking.").also { stage++ }
            57 -> npcl(FacialExpression.NEUTRAL, "At the moment, I need a ${wants(player)}. If you could get either one I'd appreciate it.").also { stage = END }
            END -> end()
        }
        return true
    }

    private fun place() = playerl(FacialExpression.ASKING, "What is this place?").also { stage = 20 }
    private fun cables() = playerl(FacialExpression.ASKING, "Why are there cables all over the cavern?").also { stage = 30 }
    private fun bye() = playerl(FacialExpression.NEUTRAL, "Goodbye.").also { stage = 40 }

    override fun newInstance(player: Player?): DialoguePlugin = TurgallDialogue(player)

    override fun getIds(): IntArray = intArrayOf(NPCs.TURGALL_5779)

    companion object {
        const val ATTR_HELPING = "/save:dka:helping"
        private const val ATTR_HEAVY = "/save:dka:heavy"
        private const val ATTR_DELICATE = "/save:dka:delicate"
        private const val GREET = 100
        private const val DELIVER = 101
        private const val END = 999

        /** The part of [parts]' kind Turgall wants now; one is picked at random the first time. */
        @JvmStatic fun request(player: Player, parts: IntArray): Int {
            val attr = if (parts === HEAVY) ATTR_HEAVY else ATTR_DELICATE
            var i = getAttribute(player, attr, -1)
            if (i !in parts.indices) { i = RandomFunction.random(parts.size); setAttribute(player, attr, i) }
            return parts[i]
        }

        fun wants(player: Player) = "${partName(request(player, HEAVY))} and a ${partName(request(player, DELICATE))}"

        fun partName(id: Int) = core.cache.def.impl.ItemDefinition.forId(id).name.lowercase()

        /** [part] delivered: the bonus for its route out and back, and the next request of its kind at random. */
        @JvmStatic fun paid(player: Player, part: Int) {
            val heavy = part in HEAVY
            val back = if (heavy) AGILITY else GRAPPLE
            val (agility, ranged) = DorgeshKaanCourse.bonus(getAttribute(player, ATTR_OUT, back), back)
            if (agility > 0) rewardXP(player, Skills.AGILITY, agility)
            if (ranged > 0) rewardXP(player, Skills.RANGE, ranged)
            setAttribute(player, if (heavy) ATTR_HEAVY else ATTR_DELICATE, RandomFunction.random(3))
            removeAttribute(player, ATTR_OUT)
            content.skill.Laps.lap(player, content.skill.Laps.DORGESH_KAAN) // academy: the Skilling master's task, a lap
        }
    }
}

/** A part used on Turgall opens his dialogue with it; his spanner takes a part from the old power station's boiler or console. */
class TurgallListener : InteractionListener {
    override fun defineListeners() {
        onUseWith(IntType.SCENERY, Items.SPANNER_10975, Scenery.BOILER_22635, Scenery.CONSOLE_22634) { player, _, with ->
            val parts = if (with.id == Scenery.BOILER_22635) HEAVY else DELICATE
            val wanted = TurgallDialogue.request(player, parts)
            if (!getAttribute(player, TurgallDialogue.ATTR_HELPING, false)) {
                sendMessage(player, "Nothing interesting happens.")
                return@onUseWith true
            }
            if (inInventory(player, wanted)) {
                sendMessage(player, "You already have a ${TurgallDialogue.partName(wanted)}.")
                return@onUseWith true
            }
            animate(player, 832)
            addItemOrDrop(player, wanted)
            setAttribute(player, DorgeshKaanCourse.ATTR_OUT, getAttribute(player, DorgeshKaanCourse.ATTR_ARRIVED, DorgeshKaanCourse.AGILITY))
            sendMessage(player, "You take a ${TurgallDialogue.partName(wanted)} from the ${with.name.lowercase()}.")
            return@onUseWith true
        }

        onUseWith(IntType.NPC, HEAVY + DELICATE, NPCs.TURGALL_5779) { player, used, with ->
            player.dialogueInterpreter.open(NPCs.TURGALL_5779, with as NPC, used.id)
            return@onUseWith true
        }
    }
}

package content.quest.templeatsenntisten

import content.data.Quests
import content.interfaces.ExperienceInterface
import content.quest.curseofarrav.MahjarratBooks
import content.quest.templeatsenntisten.TempleAtSenntisten.Companion as Q
import content.quest.templeatsenntisten.TempleIds as I
import content.skill.prayer.AncientCurses
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location

/** Dr Nabanik outside the Exam Centre: there from the quest's start until he takes the certificate. */
class NabanikNPC(at: Location) : NPC(I.NABANIK, at) {
    init { isWalks = false; isRespawn = true }
    override fun isHidden(player: Player): Boolean =
        super.isHidden(player) || Q.stage(player) !in Q.STARTED..Q.CERTIFICATE
}

/** Devious Minds' assassin by the north-west winch: there with the relic, and a while after. */
class TempleAssassinNPC(at: Location) : NPC(I.ASSASSIN, at) {
    init { isWalks = false; isRespawn = true }
    override fun isHidden(player: Player): Boolean =
        super.isHidden(player) || Q.stage(player) !in Q.ARTEFACTS until Q.COMPLETE
}

/**
 * The Temple at Senntisten's own people, items and the temple's altar; the Dig Site's winch, the Barrows chest, Terry
 * Balando and the High Priest of Entrana call in here ([winch], [barrowsChest], [TempleTalk.answer]).
 */
class TempleListeners : InteractionListener, core.api.StartupListener {

    override fun startup() {
        NabanikNPC(I.NABANIK_AT).init()
        TempleAssassinNPC(I.ASSASSIN_AT).init()
        spawn(I.AZZANADRA, I.AZZANADRA_AT, walks = false)
        I.WORKMEN_AT.forEach { spawn(I.WORKMAN, it, walks = true) }
    }

    private fun spawn(id: Int, at: Location, walks: Boolean) {
        val npc = core.game.node.entity.npc.NPC.create(id, at) // qualified: a listener's own NPC is the interaction type
        npc.isWalks = walks
        npc.isRespawn = true
        npc.init()
    }

    companion object {
        /** The north-west winch, once the temple is open: down to the temple or the old cavern. True when handled. */
        @JvmStatic
        fun winch(player: Player): Boolean {
            if (Q.stage(player) < Q.TEMPLE) return false
            val down = TempleTalk.boxes("Operating the winch to Senntisten Temple")
            sendDialogueOptions(player, "Where would you like to go?", "The Senntisten Temple.", "The Dig Site's cavern.")
            addDialogueAction(player) { p, button ->
                closeDialogue(p)
                if (button == 2) {
                    down.forEach { sendMessage(p, it) }
                    teleport(p, I.TEMPLE_ARRIVAL)
                } else {
                    sendMessage(p, "You try to climb down the rope...")
                    sendMessage(p, "You lower yourself into the shaft...")
                    teleport(p, Location.create(3352, 9753, 0))
                    sendMessage(p, "You find yourself in a cavern...")
                }
            }
            return true
        }

        /** The Barrows chest, opened with five brothers or more beaten while Azzanadra waits for the icon. */
        @JvmStatic
        fun barrowsChest(player: Player) {
            if (Q.stage(player) != Q.MISSIONS || !TempleTalk.flag(player, TempleTalk.ASKED_MORYTANIA)) return
            if (TempleTalk.flag(player, TempleTalk.ICON_GIVEN) || hasAnItem(player, I.BARROWS_ICON).container != null) return
            val beaten = player.savedData.activityData.barrowBrothers.count { it }
            if (beaten < 5) return
            addItemOrDrop(player, I.BARROWS_ICON)
            TempleTalk.set(player, TempleTalk.GOT_ICON)
            TempleTalk.boxes("Retrieving the Barrows icon").firstOrNull()?.let { sendItemDialogue(player, I.BARROWS_ICON, it) }
        }

        private val COMBAT = setOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.HITPOINTS, Skills.RANGE,
            Skills.MAGIC, Skills.SUMMONING)

        /** A reward lamp: [xp] in a skill of level 50 or more, a combat one only ([combat]) for the two combat lamps. */
        fun rub(player: Player, lamp: Int, xp: Double, combat: Boolean) {
            player.setAttribute("caller") { skill: Int, p: Player ->
                when {
                    combat && skill !in COMBAT ->
                        sendMessage(p, "The lamp grants its wishes only in Attack, Strength, Defence, Constitution, Ranged, Magic and Summoning.")
                    getStatLevel(p, skill) < 50 -> sendMessage(p, "You need a level of at least 50 in that skill to use this lamp.")
                    removeItem(p, lamp) -> {
                        rewardXP(p, skill, xp)
                        sendDialogue(p, "The lamp's power flows into you.")
                    }
                }
            }
            openInterface(player, ExperienceInterface.COMPONENT_ID)
        }
    }

    override fun defineListeners() {
        // --- the people ---
        on(intArrayOf(I.NABANIK, I.AZZANADRA, I.WORKMAN, I.ASSASSIN), IntType.NPC, "talk-to") { player, node ->
            if (!TempleTalk.answer(player, node as NPC)) sendMessage(player, "They have nothing to say to you.")
            return@on true
        }
        on(I.STRANGE_OLD_MAN, IntType.NPC, "talk-to") { player, node ->
            if (!TempleTalk.answer(player, node as NPC)) TempleTalk.oldManStandard(player, node)
            return@on true
        }

        // --- the items ---
        on(I.RUINED_BACKPACK, IntType.ITEM, "open") { player, _ ->
            TempleTalk.play(player, "Opening the ruined backpack", null)
            return@on true
        }
        on(I.LETTER, IntType.ITEM, "read") { player, _ ->
            MahjarratBooks.read(player, "Battered letter")
            TempleTalk.set(player, TempleTalk.READ_LETTER)
            return@on true
        }
        on(I.HYMNAL, IntType.ITEM, "read") { player, _ ->
            MahjarratBooks.read(player, "Ancient hymnal")
            if (isQuestComplete(player, Quests.THE_TEMPLE_AT_SENNTISTEN) && !AncientCurses.canCurse(player)) {
                setAttribute(player, AncientCurses.ATTR_HYMNAL, true)
                sendMessage(player, "You feel you could pray to Zaros at his altar now.")
            }
            return@on true
        }
        on(I.COMBAT_LAMP, IntType.ITEM, "rub") { player, _ -> rub(player, I.COMBAT_LAMP, 20000.0, true); true }
        on(I.XP_LAMP, IntType.ITEM, "rub") { player, _ -> rub(player, I.XP_LAMP, 23000.0, false); true }

        // --- the temple ---
        on(I.ALTAR, IntType.SCENERY, "pray") { player, _ ->
            if (isQuestComplete(player, Quests.THE_TEMPLE_AT_SENNTISTEN)) AncientCurses.prayAtZaros(player, true)
            else sendDialogue(player, TempleTalk.boxes("Praying at the Altar of Zaros").firstOrNull() ?: "You don't have permission to use the altar yet.")
            return@on true
        }
    }
}

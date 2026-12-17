package content.quest.rockingout

import content.data.Quests
import content.skill.thieving.Stall
import content.skill.thieving.StallThiefPulse
import content.quest.rockingout.RockingOut.Companion.ATTR_ARREST
import content.quest.rockingout.RockingOut.Companion.ATTR_CHEST
import content.quest.rockingout.RockingOut.Companion.ATTR_CUPS
import content.quest.rockingout.RockingOut.Companion.ATTR_FRANK
import content.quest.rockingout.RockingOut.Companion.ATTR_IZZY
import content.quest.rockingout.RockingOut.Companion.ATTR_KARAM
import content.quest.rockingout.RockingOut.Companion.ATTR_MESS
import content.quest.rockingout.RockingOut.Companion.ATTR_PERCH
import content.quest.rockingout.RockingOut.Companion.attr
import content.quest.rockingout.RockingOut.Companion.setAttr
import content.quest.rockingout.RockingOut.Companion.stage
import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.net.packet.PacketRepository
import core.net.packet.context.ChildPositionContext
import core.net.packet.context.DefaultContext
import core.net.packet.out.InterfaceSetAngle
import core.net.packet.out.RepositionChild
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Rocking Out's objects, items and quest-only NPCs: the Rimmington office, the cell and the island, the evidence
 * floor, the wreck off Dragontooth, Harry's hands and the ex-ex-parrot. Messages are the transcript's
 * ("qact" lines) where it has them; the few it lacks are marked "not in the transcript".
 */
class RockingOutListeners : InteractionListener, InterfaceListener {

    companion object {
        // ---- objects ----
        const val NOTICES = 31649
        const val OFFICE_LOCKER = 31460
        const val BARRED_WINDOW = 31495
        const val CELL_DOOR = 31534
        const val PIPES = 31690
        const val PIPES_TAP = 31456
        const val PIPES_JIGGLE = 31457
        const val RUBBLE = 31546
        const val SHARP_ROCK = 31541
        const val PERCH = 31691
        val PERCH_FORMS = intArrayOf(31691, 31557, 31558, 31559, 31560, 31561)
        val BEDS = intArrayOf(31687, 31452)
        const val PIER = 31651
        const val EVIDENCE_DOOR = 31454
        const val CABINET = 31543
        const val CABINET_OPEN = 31542
        const val CHAIN = 31652
        val ANCHOR = intArrayOf(31562, 31563, 31564)
        const val CHEST = 31653
        const val CHEST_OPEN = 31654
        val MESS = intArrayOf(31689, 31592, 31593)
        const val IDOL_LOC = 31594
        const val SLAB = 15774

        // ---- NPCs that only this quest uses ----
        const val SERGEANT = NPCs.CUSTOMS_SERGEANT_7830
        const val MUFASSAH = NPCs.SHIPS_MUFASSAH_50_7825
        val BRASS_HARRY = intArrayOf(NPCs.BRASS_HAND_HARRY_7854)
        val LOCKER_OFFICERS = intArrayOf(NPCs.LOCKER_OFFICER_7842, NPCs.LOCKER_OFFICER_7843)
        val KARAMTHULHU = intArrayOf(7858, NPCs.KARAMTHULHU_7826)

        /** Where Wanda's file is, and the two other single-file cabinets (top floor, plane 2). */
        val WANDA_CABINET = Location(3029, 2982, 2)
        val SINGLE_CABINETS = mapOf(WANDA_CABINET to "Wanda the Fish", Location(3029, 2980, 2) to "Sixty-seven Assyrian Assassins", Location(3027, 2982, 2) to "T the Pitier")

        /** Harry's stew: the worn top comes off reeking of fish. */
        fun stew(player: Player) {
            setAttribute(player, ATTR_CUPS, 3)
            if (removeItem(player, RockingOut.PRISON_TOP, Container.EQUIPMENT) || removeItem(player, RockingOut.PRISON_TOP)) {
                addItemOrDrop(player, RockingOut.FISHY_TOP)
            } else if (!RockingOut.hasItem(player, RockingOut.FISHY_TOP)) addItemOrDrop(player, RockingOut.FISHY_TOP)
        }

        /** The cell, with the tile under its door (the bars stand on that tile's south edge). */
        fun inCell(player: Player) = player.location.z == 0 &&
            ((player.location.x in 3032..3033 && player.location.y == 2987) || (player.location.x == 3033 && player.location.y == 2986))
        private fun talk(player: Player, d: DialogueLabeller, npcId: Int) = openDialogue(player, d, NPC(npcId))
    }

    override fun defineListeners() {
        // ===================== Rimmington Customs Office =====================
        on(31459, IntType.SCENERY, "talk-to") { player, _ -> DialogueLabeller.open(player, CustomsSergeantDialogue(), NPC(SERGEANT)); true } // at his desk
        on(SERGEANT, IntType.NPC, "chat") { player, node -> DialogueLabeller.open(player, CustomsSergeantDialogue(), node as NPC); true }

        on(NOTICES, IntType.SCENERY, "read") { player, _ ->
            setAttribute(player, "${RockingOut.A}notice", true)
            openDialogue(player, NoticeDialogue(), NPC(SERGEANT))
            true
        }

        on(OFFICE_LOCKER, IntType.SCENERY, "store") { player, _ ->
            when {
                getAttribute(player, ATTR_ARREST, false) -> {
                    if (player.familiarManager.hasFamiliar()) player.familiarManager.dismiss()
                    dumpContainer(player, player.inventory)
                    dumpContainer(player, player.equipment)
                    player.appearance.sync()
                    sendMessage(player, "You store your belongings in the locker.") // not in the transcript
                }
                isQuestComplete(player, Quests.ROCKING_OUT) -> openDepositBox(player)
                else -> talk(player, LockerRefusalDialogue(), SERGEANT)
            }
            true
        }

        // ===================== The cell =====================
        on(BARRED_WINDOW, IntType.SCENERY, "shout-through") { player, _ ->
            openDialogue(player, RalphWindowDialogue(), findLocalNPC(player, 7859) ?: NPC(NPCs.YOUNG_RALPH_7834)); true
        }
        onUseWith(IntType.SCENERY, RockingOut.TIN_CUP, BARRED_WINDOW) { player, _, _ ->
            sendMessage(player, "The tin cup makes some noise, but not enough to make Ralph turn around."); true
        }
        onUseWith(IntType.SCENERY, RockingOut.PUMP_AND_GULL, BARRED_WINDOW) { player, _, _ ->
            if (stage(player) != RockingOut.ARRESTED) return@onUseWith false
            if (!removeItem(player, RockingOut.PUMP_AND_GULL)) return@onUseWith true
            addItemOrDrop(player, RockingOut.VACUUM_PUMP)
            RockingOutCutscenes.gull(player)
            true
        }

        on(CELL_DOOR, IntType.SCENERY, "shout-through") { player, _ ->
            if (!inCell(player)) sendMessage(player, "There is no reason to shout through the bars, as you were the only one in the cell, and you are not there right now. Or are you?")
            else talk(player, CellDoorDialogue("shout"), NPCs.HEAVY_HANDED_HARRY_7840)
            true
        }
        on(CELL_DOOR, IntType.SCENERY, "open") { player, _ ->
            if (!inCell(player)) {
                sendMessage(player, "It is very easy to get back into the cell, oddly enough.")
                teleport(player, RockingOut.CELL)
            } else talk(player, CellDoorDialogue("open"), NPCs.HEAVY_HANDED_HARRY_7840)
            true
        }
        onUseWith(IntType.SCENERY, RockingOut.TIN_CUP, CELL_DOOR) { player, _, _ ->
            val cups = getAttribute(player, ATTR_CUPS, 0)
            talk(player, CellDoorDialogue(if (attr(player, ATTR_PERCH) > 0) "cup3" else "cup${cups.coerceAtMost(3)}"), NPCs.HEAVY_HANDED_HARRY_7840)
            if (cups < 2) setAttribute(player, ATTR_CUPS, cups + 1)
            true
        }
        onUseWith(IntType.SCENERY, RockingOut.CONFESSION, CELL_DOOR) { player, _, _ -> talk(player, CellDoorDialogue("confession"), NPCs.HEAVY_HANDED_HARRY_7840); true }
        onUseWith(IntType.SCENERY, RockingOut.LOCKPICK, CELL_DOOR) { player, _, _ ->
            if (!inCell(player)) { sendMessage(player, "It is very easy to get back into the cell, oddly enough."); teleport(player, RockingOut.CELL); return@onUseWith true }
            lock(player, 3)
            animate(player, 832)
            queueScript(player, 2) {
                if (RandomFunction.random(4) == 0) {
                    // not in the transcript: the RS quick guide's "the lock is rusty, and the lockpick does not work"
                    sendMessage(player, "The lock is rusty, and the lockpick does not work.")
                } else {
                    sendMessage(player, "You pick the lock on the door with the specialised lockpicks, and slip out into the corridor.")
                    teleport(player, RockingOut.OUTSIDE_CELL)
                }
                return@queueScript stopExecuting(player)
            }
            true
        }
        onUseWithWildcard(IntType.SCENERY, { used, with -> with == CELL_DOOR && used !in intArrayOf(RockingOut.TIN_CUP, RockingOut.CONFESSION, RockingOut.LOCKPICK) }) { player, _, _ ->
            sendMessage(player, "You waive the item back and forth against the bars. Nothing interesting happens."); true
        }

        on(intArrayOf(PIPES, PIPES_TAP), IntType.SCENERY, "listen") { player, _ -> sendMessage(player, "You listen carefully to the tapping."); true }
        on(intArrayOf(PIPES, PIPES_TAP), IntType.SCENERY, "tap") { player, _ ->
            if (RockingOut.hasItem(player, RockingOut.PIPE) || stage(player) != RockingOut.ARRESTED) { sendMessage(player, "You hear a hollow, distant tapping. What remains of the pipe will not shake loose."); return@on true }
            lock(player, 12)
            sendMessage(player, "You listen carefully to the tapping.")
            queueScript(player, 1) { st ->
                when (st) {
                    0 -> { sendPlayerDialogue(player, "I think there is a prisoner in a lower cell trying to communicate with me. Now, I'm no expert on codes, but I'll give this a try.", core.game.dialogue.FacialExpression.THINKING); return@queueScript delayScript(player, 3) }
                    1 -> { animate(player, 832); sendMessage(player, "You carefully tap out what you think is a message to the prisoner below."); return@queueScript delayScript(player, 2) }
                    2 -> { sendPlayerDialogue(player, "I wonder if they understood.", core.game.dialogue.FacialExpression.ASKING); return@queueScript delayScript(player, 3) }
                    3 -> { sendMessage(player, "A furious tapping begins on the pipe! The whole thing shudders under the hammering blows of the other prisoner."); sendPlayerDialogue(player, "Err, looks like my rudimentary tapping skills might have caused a faux-pas!", core.game.dialogue.FacialExpression.WORRIED); return@queueScript delayScript(player, 3) }
                    else -> {
                        sendMessage(player, "With one last flurry of blows the pipe vibrates clean off. You scoop up the pipe before the guard sees it.")
                        addItemOrDrop(player, RockingOut.PIPE)
                        RockingOut.refresh(player)
                        sendPlayerDialogue(player, "A piece of pipe would come in very handy, if I think about it.", core.game.dialogue.FacialExpression.THINKING)
                        unlock(player)
                        return@queueScript stopExecuting(player)
                    }
                }
            }
            true
        }
        on(intArrayOf(PIPES, PIPES_JIGGLE), IntType.SCENERY, "jiggle") { player, _ ->
            sendMessage(player, "You hear a hollow, distant tapping. What remains of the pipe will not shake loose."); true
        }

        on(BEDS, IntType.SCENERY, "search") { player, _ ->
            if (getVarbit(player, RockingOut.VB_BED) == 1 && !inInventory(player, RockingOut.LOCKPICK)) {
                addItemOrDrop(player, RockingOut.LOCKPICK)
                sendMessage(player, "You search the mattress and find the lockpicks that Izzy left.")
                RockingOut.refresh(player)
            } else sendMessage(player, "You find nothing of interest.") // not in the transcript
            true
        }

        // ===================== Outside the hole =====================
        on(RUBBLE, IntType.SCENERY, "search") { player, _ ->
            if (stage(player) == RockingOut.ARRESTED && !RockingOut.hasItem(player, RockingOut.ACCORDION) && !RockingOut.hasItem(player, RockingOut.HOLEY_ACCORDION) &&
                !RockingOut.hasItem(player, RockingOut.PIPE_ACCORDION) && !RockingOut.hasItem(player, RockingOut.VACUUM_PUMP) && !RockingOut.hasItem(player, RockingOut.PUMP_AND_GULL)) {
                addItemOrDrop(player, RockingOut.ACCORDION)
                sendMessage(player, "You find an old accordion.")
                sendPlayerDialogue(player, "I wonder what I can do with this.", core.game.dialogue.FacialExpression.THINKING)
            } else sendPlayerDialogue(player, "I think I've got everything I need from that heap for now.")
            true
        }
        onUseWith(IntType.SCENERY, RockingOut.EMPTY_INK, SHARP_ROCK) { player, _, _ ->
            if (!removeItem(player, RockingOut.EMPTY_INK)) return@onUseWith true
            addItemOrDrop(player, RockingOut.SMASHED_BOTTLE)
            sendMessage(player, "You smash the bottom of the bottle on the sharp rock.")
            sendPlayerDialogue(player, "You know, I could fight my way to freedom with this broken bottle, or try something else. Something less stupid.")
            true
        }
        onUseWith(IntType.SCENERY, RockingOut.FISHY_TOP, *PERCH_FORMS) { player, _, _ ->
            if (attr(player, ATTR_PERCH) > 0 || !removeItem(player, RockingOut.FISHY_TOP)) return@onUseWith true
            setAttr(player, ATTR_PERCH, 2)
            sendMessage(player, "A seagull flies down and begins pecking at the fishy shirt.")
            sendPlayerDialogue(player, "Seagulls are noisy birds. I wonder if I could use it to disrupt the guard's picnic.", core.game.dialogue.FacialExpression.THINKING)
            true
        }
        onUseWith(IntType.SCENERY, RockingOut.VACUUM_PUMP, *PERCH_FORMS) { player, _, _ ->
            if (attr(player, ATTR_PERCH) != 2) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            lock(player, 7)
            sendMessage(player, "You point the pipe at the seagull as unobtrusively as a ${if (player.isMale) "man" else "woman"} can aim a home-made vacuum pump.")
            sendChat(player, "Steady...")
            queueScript(player, 3) { st ->
                when (st) {
                    0 -> { sendMessage(player, "The seagull eyes you curiously as you point the vacuum pump at it. It turns to fly away."); sendChat(player, "Gotcha!"); return@queueScript delayScript(player, 2) }
                    else -> {
                        if (removeItem(player, RockingOut.VACUUM_PUMP)) addItemOrDrop(player, RockingOut.PUMP_AND_GULL)
                        setAttr(player, ATTR_PERCH, 1)
                        sendMessage(player, "With a loud squawk the seagull is sucked into the pipe. The gull eyes you evilly, but appears firmly wedged into the pipe.")
                        sendPlayerDialogue(player, "Well, now that I have this seagull in a tube, I can use it to attract Young Ralph's attention.")
                        unlock(player)
                        return@queueScript stopExecuting(player)
                    }
                }
            }
            true
        }
        onUseWith(IntType.SCENERY, RockingOut.NOTE, *PERCH_FORMS) { player, _, _ ->
            sendPlayerDialogue(player, "I'm sure that rehearsing what I wrote on the note has some value but, since Ralph is deaf, I have no need to say it out loud. And why am I talking to this seagull?")
            sendMessage(player, "If the seagull has any answers, it declines to share them with you."); true
        }
        onUseWith(IntType.SCENERY, RockingOut.PIPE, *PERCH_FORMS) { player, _, _ ->
            sendMessage(player, "You try to stun the seagull with the pip but it ducks away, cawing and snapping at you."); true
        }
        onUseWithWildcard(IntType.SCENERY, { used, with -> with in PERCH_FORMS && used !in intArrayOf(RockingOut.FISHY_TOP, RockingOut.VACUUM_PUMP, RockingOut.NOTE, RockingOut.PIPE) }) { player, _, _ ->
            sendMessage(player, "The seagull snaps its beak at you and threatens to fly away."); true
        }

        on(PIER, IntType.SCENERY, "dive") { player, _ -> openDialogue(player, PierDialogue(), NPC(NPCs.YOUNG_RALPH_7834)); true }

        // ===================== The prison's own things =====================
        onUseWith(IntType.ITEM, RockingOut.QUILL, RockingOut.INK) { player, _, _ ->
            if (removeItem(player, RockingOut.QUILL)) addItemOrDrop(player, RockingOut.INKY_QUILL)
            sendMessage(player, "You dip the quill in the ink.") // not in the transcript
            true
        }
        onUseWith(IntType.ITEM, RockingOut.INKY_QUILL, RockingOut.PAPER) { player, _, _ ->
            talk(player, CellDoorDialogue("write"), NPCs.HEAVY_HANDED_HARRY_7840); true
        }
        onUseWith(IntType.ITEM, RockingOut.INKY_QUILL, RockingOut.CONFESSION, RockingOut.NOTE) { player, _, _ ->
            sendPlayerDialogue(player, "I don't think there is anything else I can add to this."); true
        }
        onUseWith(IntType.ITEM, RockingOut.INK, RockingOut.PAPER) { player, _, _ ->
            if (!removeItem(player, RockingOut.INK) || !removeItem(player, RockingOut.PAPER)) return@onUseWith true
            addItemOrDrop(player, RockingOut.INKY_PAPER); addItemOrDrop(player, RockingOut.EMPTY_INK)
            sendMessage(player, "The cheap ink soaks into the paper, leaving you with a damp, inky, sticky wad.")
            sendPlayerDialogue(player, "I'm sure that this sticky paper will come in handy. I wonder if there is anything I can use this bottle for.")
            true
        }
        onUseWith(IntType.ITEM, RockingOut.SMASHED_BOTTLE, RockingOut.ACCORDION) { player, _, _ ->
            if (!removeItem(player, RockingOut.ACCORDION)) return@onUseWith true
            removeItem(player, RockingOut.SMASHED_BOTTLE)
            addItemOrDrop(player, RockingOut.HOLEY_ACCORDION)
            sendMessage(player, "You carefully grind the broken bottle into the side of the accordion, until a neat hole can be seen through to the workings.")
            sendPlayerDialogue(player, "While it ruins the instrument, I'm sure I can find a use for it.")
            true
        }
        onUseWith(IntType.ITEM, RockingOut.PIPE, RockingOut.HOLEY_ACCORDION) { player, _, _ ->
            if (!removeItem(player, RockingOut.HOLEY_ACCORDION) || !removeItem(player, RockingOut.PIPE)) return@onUseWith true
            addItemOrDrop(player, RockingOut.PIPE_ACCORDION)
            sendMessage(player, "You insert the pipe into the hole in the accordion. It is just too thin to sit flush with the edges.")
            sendPlayerDialogue(player, "Hmmm, it doesn't seem to quite fit properly.")
            true
        }
        onUseWith(IntType.ITEM, RockingOut.INKY_PAPER, RockingOut.PIPE_ACCORDION) { player, _, _ ->
            if (!removeItem(player, RockingOut.PIPE_ACCORDION) || !removeItem(player, RockingOut.INKY_PAPER)) return@onUseWith true
            addItemOrDrop(player, RockingOut.VACUUM_PUMP)
            sendMessage(player, "The sticky paper wad fills the gap nicely, although you do get ink all over your fingers putting it in place.")
            sendPlayerDialogue(player, "Well, now I've made this, I can use it to...um... do something?")
            true
        }
        on(RockingOut.ACCORDION, IntType.ITEM, "play") { player, _ -> sendMessage(player, "The accordion makes a sad clunking noise. No wonder it was thrown away."); true }
        on(RockingOut.HOLEY_ACCORDION, IntType.ITEM, "play") { player, _ -> sendMessage(player, "The accordion was broken BEFORE you drilled a hole in it. You can barely coax a whistle from it now. On the plus side, at least it has stopped clunking."); true }
        on(intArrayOf(RockingOut.PIPE_ACCORDION, RockingOut.VACUUM_PUMP), IntType.ITEM, "play") { player, _ -> sendMessage(player, "The accordion makes a whistling noise through the pipe, but it is distinctly tuneless. At least this time the pipe is more secure, thanks to the paper."); true }
        on(RockingOut.PUMP_AND_GULL, IntType.ITEM, "play") { player, _ -> sendMessage(player, "If you try to play that, the seagull will be propelled out. Hilarious as that would no doubt be, you'd have to get another seagull, so it's not worth the effort."); true }

        // ===================== The evidence floor =====================
        on(EVIDENCE_DOOR, IntType.SCENERY, "open") { player, node ->
            if (player.location.x >= node.location.x) {
                if (!RockingOut.customsDisguise(player)) { sendMessage(player, "The door is locked."); return@on true } // not in the transcript
                openDialogue(player, EvidenceDoorDialogue(node.location), NPC(NPCs.LOCKER_OFFICER_7842))
            } else core.game.global.action.DoorActionHandler.handleDoor(player, node as Scenery)
            true
        }
        on(LOCKER_OFFICERS, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, LockerOfficerDialogue(), node as NPC); true }
        on(intArrayOf(CABINET, CABINET_OPEN), IntType.SCENERY, "open", "search") { player, node ->
            val loc = node.location
            val needsFile = attr(player, ATTR_IZZY) == 1 && !RockingOut.hasItem(player, RockingOut.BROOCH)
            when {
                needsFile -> openDialogue(player, CabinetDialogue(SINGLE_CABINETS[loc]), NPC(NPCs.LOCKER_OFFICER_7842))
                isQuestComplete(player, Quests.ROCKING_OUT) && Stall.CUSTOMS_EVIDENCE_FILES.fullIDs.contains(node.id) ->
                    player.pulseManager.run(StallThiefPulse(player, node as Scenery, Stall.CUSTOMS_EVIDENCE_FILES))
                else -> sendMessage(player, "You open the cabinet and leaf through the files. There is nothing here you need.") // not in the transcript
            }
            true
        }

        // ===================== Braindeath Island =====================
        onUseWith(IntType.NPC, Items.CHARCOAL_973, NPCs.LUKE_50PERCENT_2828) { player, _, with ->
            if (attr(player, ATTR_FRANK) != 2 || !inInventory(player, RockingOut.PLANS)) {
                sendMessage(player, "You will be unable to make the rubbing without some charcoal and the incomplete plans."); return@onUseWith true
            }
            if (!removeItem(player, RockingOut.PLANS)) return@onUseWith true
            addItemOrDrop(player, RockingOut.RUBBING)
            sendMessage(player, "While Luke is distracted, you wrap the plans around his leg and make a rubbing, getting a lovely replica of Rabid Jack's signature.")
            DialogueLabeller.open(player, LukeRubbingDialogue(), with as NPC)
            true
        }

        // ===================== Mos Le'Harmless =====================
        on(MUFASSAH, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MufassahDialogue(), node as NPC); true }
        on(BRASS_HARRY, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, BrassHandHarryDialogue(), node as NPC); true }
        for ((i, hand) in RockingOut.BROKEN_HANDS.withIndex()) {
            on(hand, IntType.ITEM, "take-apart") { player, _ ->
                if (removeItem(player, hand)) {
                    addItemOrDrop(player, RockingOut.HAND_PIECES[i])
                    sendMessage(player, "You take the broken hand apart.") // not in the transcript
                }
                true
            }
        }
        onUseWith(IntType.ITEM, RockingOut.HAND_PIECES, *RockingOut.HAND_PIECES) { player, _, _ -> BrassHandPuzzle.open(player); true }
        onUseWith(IntType.ITEM, RockingOut.INK_PAD, RockingOut.BRASS_HAND) { player, _, _ ->
            if (removeItem(player, RockingOut.BRASS_HAND)) addItemOrDrop(player, RockingOut.INKY_HAND)
            true
        }
        onUseWith(IntType.ITEM, RockingOut.INKY_HAND, RockingOut.HARRY_PAPER) { player, _, _ ->
            if (!removeItem(player, RockingOut.HARRY_PAPER)) return@onUseWith true
            removeItem(player, RockingOut.INKY_HAND)
            addItemOrDrop(player, RockingOut.BRASS_HAND)
            addItemOrDrop(player, RockingOut.HARRY_MARK)
            sendMessage(player, "You press the hand into the ink pad. You make the mark of a brass hand on the paper. While you can use it now, it's only polite to show it to Harry first.")
            true
        }

        // ===================== The wreck off Dragontooth =====================
        on(CHAIN, IntType.SCENERY, "dive") { player, _ ->
            when {
                !inEquipment(player, Items.FISHBOWL_HELMET_7534) || !inEquipment(player, Items.DIVING_APPARATUS_7535) ->
                    sendMessage(player, "You need to wear a fishbowl helmet and diving apparatus to dive.") // not in the transcript
                player.equipment.get(EquipmentContainer.SLOT_WEAPON) != null || player.equipment.get(EquipmentContainer.SLOT_SHIELD) != null ->
                    sendMessage(player, "You will need both hands free to dive.") // the quick guide's words
                player.settings.weight > 28.0 ->
                    sendMessage(player, "You are too heavy to swim down the chain. You need to weigh less than 28kg.") // not in the transcript
                else -> {
                    lock(player, 4)
                    animate(player, 6723)
                    queueScript(player, 2) {
                        teleport(player, RockingOut.SEABED)
                        openOverlay(player, RockingOutCutscenes.IFACE_UNDERWATER)
                        player.musicPlayer.unlock(550) // Something Fishy
                        return@queueScript stopExecuting(player)
                    }
                }
            }
            true
        }
        on(ANCHOR, IntType.SCENERY, "climb") { player, _ ->
            closeOverlay(player)
            teleport(player, RockingOut.CHAIN_TOP)
            true
        }
        on(KARAMTHULHU, IntType.NPC, "catch") { player, node ->
            if (attr(player, ATTR_KARAM) > 0 || RockingOut.hasItem(player, RockingOut.KEY)) return@on true
            animate(player, 6999)
            addItemOrDrop(player, RockingOut.KEY)
            setAttr(player, ATTR_KARAM, 1)
            sendMessage(player, "You catch the karamthulhu. It was carrying a key.") // not in the transcript
            true
        }
        on(CHEST, IntType.SCENERY, "open") { player, node ->
            if (attr(player, ATTR_CHEST) == 0 && !inInventory(player, RockingOut.KEY)) { sendMessage(player, "The chest is locked."); return@on true } // not in the transcript
            if (attr(player, ATTR_CHEST) == 0) { removeItem(player, RockingOut.KEY); setAttribute(player, ATTR_CHEST, 1) }
            animate(player, 536)
            replaceScenery(node as Scenery, CHEST_OPEN, 100)
            true
        }
        on(CHEST_OPEN, IntType.SCENERY, "search") { player, _ ->
            if (attr(player, ATTR_CHEST) == 0) { sendMessage(player, "The chest is empty."); return@on true }
            if (RockingOut.hasItem(player, RockingOut.CROWBAR)) { sendMessage(player, "The chest is empty."); return@on true } // not in the transcript
            addItemOrDrop(player, RockingOut.CROWBAR)
            sendMessage(player, "You find a crowbar in the chest.") // not in the transcript
            true
        }
        on(MESS, IntType.SCENERY, "dig") { player, _ ->
            if (!inInventory(player, RockingOut.CROWBAR)) { sendMessage(player, "You need something to lever the planks out of the way."); return@on true } // not in the transcript
            val m = attr(player, ATTR_MESS)
            if (m >= 4) return@on true
            animate(player, 830)
            lock(player, 2)
            setAttr(player, ATTR_MESS, m + 1)
            sendMessage(player, when (m) {
                0 -> "You lever the worst of the rotten planking out of the way with the crowbar."
                3 -> "You uncover an idol."
                else -> "You dig through the sand."
            }) // the walkthrough's words for the planks; the sand and the idol are not in the transcript
            true
        }
        on(IDOL_LOC, IntType.SCENERY, "take") { player, _ ->
            if (RockingOut.hasItem(player, RockingOut.IDOL) || attr(player, RockingOut.ATTR_BILL) >= 3) return@on true
            addItemOrDrop(player, RockingOut.IDOL)
            setAttr(player, ATTR_MESS, 0)
            true
        }

        // ===================== The ex-ex-parrot =====================
        onUseWith(IntType.ITEM, RockingOut.EX_PARROT, RockingOut.MAGIC_CAGE) { player, _, _ ->
            if (removeItem(player, RockingOut.EX_PARROT) && removeItem(player, RockingOut.MAGIC_CAGE)) {
                addItemOrDrop(player, RockingOut.CAGED_PARROT)
                sendMessage(player, "You put the ex-parrot into the cage. It pines woefully.")
            }
            true
        }
        onUseWith(IntType.SCENERY, RockingOut.CAGED_PARROT, SLAB) { player, _, _ ->
            if (!hasLevelStat(player, Skills.SUMMONING, 71)) { sendMessage(player, "You need a Summoning level of 71 to do that."); return@onUseWith true }
            if (removeItem(player, RockingOut.CAGED_PARROT)) {
                addItemOrDrop(player, RockingOut.CAGED_EX_EX)
                sendMessage(player, "The ex-parrot in the magic cage un-ceases to be!")
            }
            true
        }
        on(RockingOut.CAGED_PARROT, IntType.ITEM, "remove") { player, _ ->
            if (freeSlots(player) < 1) { sendMessage(player, "You don't have enough inventory space."); return@on true }
            if (removeItem(player, RockingOut.CAGED_PARROT)) { addItemOrDrop(player, RockingOut.EX_PARROT); addItemOrDrop(player, RockingOut.MAGIC_CAGE) }
            true
        }
        on(RockingOut.CAGED_EX_EX, IntType.ITEM, "remove") { player, _ ->
            if (freeSlots(player) < 1) { sendMessage(player, "You don't have enough inventory space."); return@on true }
            if (removeItem(player, RockingOut.CAGED_EX_EX)) { addItemOrDrop(player, RockingOut.EX_EX_PARROT); addItemOrDrop(player, RockingOut.MAGIC_CAGE) }
            true
        }
    }

    override fun defineInterfaceListeners() {
        on(BrassHandPuzzle.IFACE) { player, _, _, buttonID, _, _ -> BrassHandPuzzle.click(player, buttonID); true }
        onClose(BrassHandPuzzle.IFACE) { player, _ -> removeAttribute(player, BrassHandPuzzle.ATTR); true }
    }
}

/** The Customs Office notice board: the player's own three ships. */
class NoticeDialogue : DialogueLabeller() {
    override fun addConversation() {
        val s = RockingOut.ships(player!!)
        line("There is a note pinned here:")
        line("Congratulations to the crew of ${s[0]}. Last week, they successfully sank ${s[1]}, and carried out a boarding of ${s[2]}, off the coast of Port Khazard, although the latter managed to disengage. Drinks are on us, lads!")
    }
}

/** "Hey! Nobody stores anything in there unless they are under arrest." */
class LockerRefusalDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(core.game.dialogue.ChatAnim.ANGRY, "Hey! Nobody stores anything in there unless they are under arrest.")
    }
}

/** Jailbird: the pier on the Rock's east side. */
class PierDialogue : DialogueLabeller() {
    override fun addConversation() {
        line("If you jump off this pier, you will lose some items and swim to Karamja.")
        options(
            DialogueOption("dive", "Dive", skipPlayer = true),
            DialogueOption("stay", "Don't dive", skipPlayer = true)
        )
        label("dive")
        exec { player, _ ->
            RockingOut.leaveRock(player)
            teleport(player, RockingOut.KARAMJA_SHORE)
            sendMessage(player, "You make it back from the prison by swimming through the channel, although the effort leaves you breathless.")
            sendMessage(player, "You lose the items you were holding and wearing on the swim back to shore.")
            player.settings.runEnergy = 0.0
        }
        label("stay")
    }
}

/** "Hello in there! I'm here to get some evidence." */
class EvidenceDoorDialogue(private val door: Location) : DialogueLabeller() {
    override fun addConversation() {
        player("Hello in there! I'm here to get some evidence.")
        npc("Okay, come on in.")
        line("You hear bolts and bars being drawn back.")
        exec { player, _ -> teleport(player, door.transform(-1, 0, 0)) }
    }
}

/** Customs Officers on Rock Island: they leave a disguised prisoner alone and drop the uniform the quest needs. */
class CustomsOfficerBehavior : NPCBehavior(NPCs.CUSTOMS_OFFICER_7837, NPCs.CUSTOMS_OFFICER_7838) {
    override fun canSelectTarget(self: NPC, target: Entity): Boolean =
        !(target is Player && (RockingOut.customsDisguise(target) || RockingOut.stage(target) < RockingOut.ARRESTED))

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && RockingOut.stage(attacker) < RockingOut.ARRESTED) {
            if (shouldSendMessage) sendMessage(attacker, "You have no reason to attack a customs officer.") // not in the transcript
            return false
        }
        return true
    }

    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        drops.add(Item(Items.BONES_526))
        if (killer is Player) {
            for (id in intArrayOf(RockingOut.CUSTOMS_HAT, RockingOut.CUSTOMS_SHIRT, RockingOut.CUSTOMS_TROUSERS)) {
                if (!RockingOut.hasItem(killer, id)) drops.add(Item(id))
            }
        }
        if (RandomFunction.random(2) == 0) drops.add(Item(Items.MITHRIL_SCIMITAR_1329))
    }
}

/**
 * Harry's spare hand (interface 159, "hand builder"): five pieces (components 19-23: fingers, hand, thumb, wrist,
 * brace) start in the tray on the right and are moved onto the silhouette (component 17 at 51,33) with the arrow
 * buttons (27 up, 28 right, 29 left, 30 down), turned with 24/25 and reset with 26. The interface carries no client
 * script, so the server keeps every piece's place and turn. Where each piece sits on the silhouette is not in any
 * source here: the targets below are laid out from the pieces' sizes (see the report).
 */
object BrassHandPuzzle {
    const val IFACE = 159
    const val ATTR = "rocko:hand"
    const val STEP = 8
    const val SLACK = 8
    /** Components 19-23 in interface order, and the item each one is. */
    private val COMPONENTS = intArrayOf(19, 20, 21, 22, 23)
    /** Start: the tray layers 31-35. */
    private val START = arrayOf(intArrayOf(254, 21), intArrayOf(378, 98), intArrayOf(291, 167), intArrayOf(265, 140), intArrayOf(401, 40))
    /** Goal on the silhouette: fingers over hand, thumb at the side, wrist then brace below; the brace turned over. */
    private val GOAL = arrayOf(intArrayOf(76, 33), intArrayOf(78, 140), intArrayOf(166, 160), intArrayOf(90, 254), intArrayOf(98, 272))
    private val GOAL_TURN = intArrayOf(0, 0, 0, 0, 2)

    class State {
        val at = Array(5) { START[it].clone() }
        val turn = IntArray(5)
        var selected = 0
    }

    private fun state(player: Player): State = player.getAttribute<State>(ATTR) ?: State().also { player.setAttribute(ATTR, it) }

    fun open(player: Player) {
        if (!inInventory(player, Items.HAMMER_2347)) { sendMessage(player, "You need a hammer to put the hand back together."); return } // not in the transcript
        if (!inInventory(player, Items.BRONZE_WIRE_1794, 2)) { sendMessage(player, "You need 2 rolls of bronze wire to put the hand back together."); return } // not in the transcript
        if (!RockingOut.HAND_PIECES.all { inInventory(player, it) }) { sendMessage(player, "You need all five pieces of the hand."); return } // not in the transcript
        player.setAttribute(ATTR, State())
        openInterface(player, IFACE)
        draw(player)
    }

    fun click(player: Player, button: Int) {
        val s = state(player)
        when (button) {
            in 19..23 -> s.selected = button - 19
            24 -> s.turn[s.selected] = (s.turn[s.selected] + 3) % 4
            25 -> s.turn[s.selected] = (s.turn[s.selected] + 1) % 4
            26 -> { player.setAttribute(ATTR, State()); draw(player); return }
            27 -> s.at[s.selected][1] -= STEP
            28 -> s.at[s.selected][0] += STEP
            29 -> s.at[s.selected][0] -= STEP
            30 -> s.at[s.selected][1] += STEP
            13 -> { closeInterface(player); return }
            else -> return
        }
        draw(player)
        if (solved(s)) finish(player)
    }

    private fun solved(s: State) = (0..4).all { i ->
        Math.abs(s.at[i][0] - GOAL[i][0]) <= SLACK && Math.abs(s.at[i][1] - GOAL[i][1]) <= SLACK && s.turn[i] % 4 == GOAL_TURN[i]
    }

    private fun draw(player: Player) {
        val s = state(player)
        for (i in 0..4) {
            PacketRepository.send(RepositionChild::class.java, ChildPositionContext(player, IFACE, COMPONENTS[i], s.at[i][0], s.at[i][1]))
            PacketRepository.send(InterfaceSetAngle::class.java, DefaultContext(player, 0, 400, s.turn[i] * 512, IFACE, COMPONENTS[i]))
        }
    }

    private fun finish(player: Player) {
        closeInterface(player)
        if (!RockingOut.HAND_PIECES.all { inInventory(player, it) } || !inInventory(player, Items.BRONZE_WIRE_1794, 2)) return
        for (id in RockingOut.HAND_PIECES) removeItem(player, id)
        removeItem(player, Item(Items.BRONZE_WIRE_1794, 2))
        addItemOrDrop(player, RockingOut.BRASS_HAND)
        animate(player, 898)
        sendMessage(player, "You wire the pieces together into a working brass hand.") // not in the transcript
    }
}
